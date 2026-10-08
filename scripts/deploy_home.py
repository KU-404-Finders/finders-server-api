"""Deploy a verified application pair onto an already prepared pgvector host."""

import argparse
import fcntl
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time


class DeploymentError(RuntimeError):
    pass


def read_settings(path):
    result = {}
    for raw in path.read_text().splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if "=" not in line:
            raise DeploymentError(f"Invalid setting in {path.name}")
        key, value = line.split("=", 1)
        key, value = key.strip(), value.strip()
        if not re.fullmatch(r"[A-Z][A-Z0-9_]*", key) or key in result:
            raise DeploymentError(f"Invalid or duplicate setting in {path.name}")
        if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
            value = value[1:-1]
        if any(char in value for char in "$`\n\r"):
            raise DeploymentError(f"Use literal values in {path.name}")
        result[key] = value
    return result


def validate_image(value, repository=None, require_digest=True):
    if require_digest:
        valid = re.fullmatch(r"[a-z0-9][a-z0-9._:/-]*@sha256:[a-f0-9]{64}", value)
    else:
        valid = re.fullmatch(r"[a-z0-9][a-z0-9._:/@-]*", value)
    if not valid or (repository and not value.startswith(repository + ("@" if require_digest else ":"))
                     and not value.startswith(repository + "@")):
        raise DeploymentError("Invalid image reference; releases must use registry digests")
    return value


def release_environment(server, ai, enabled=True):
    return {
        "FINDERS_IMAGE": server,
        "FINDERS_AI_IMAGE": ai,
        "FINDERS_SPRING_PROFILES": "prod,features" if enabled else "prod",
        "FINDERS_AI_ENABLED": "true" if enabled else "false",
    }


def write_settings(path, values):
    path.write_text("".join(f"{key}={value}\n" for key, value in values.items()))
    path.chmod(0o600)


class Docker:
    def __call__(self, *arguments):
        environment = {key: value for key, value in os.environ.items()
                       if not key.startswith("FINDERS_")
                       and key not in {"POSTGRES_DB", "POSTGRES_USER", "POSTGRES_PASSWORD"}}
        completed = subprocess.run(["docker", *arguments], env=environment,
                                   text=True, capture_output=True)
        if completed.returncode:
            # Compose errors can contain interpolated secrets; keep raw output private.
            raise DeploymentError(f"Docker operation failed: {' '.join(arguments[:2])}")
        return completed.stdout.strip()


class HomeDeployment:
    def __init__(self, app_home, source, server_image, ai_image, docker=None,
                 health_timeout=900, sleep=time.sleep, clock=time.monotonic):
        self.home = Path(app_home).resolve()
        self.source = Path(source).resolve()
        self.server = validate_image(server_image, "ghcr.io/ku-404-finders/finders-server-api")
        self.ai = validate_image(ai_image, "ghcr.io/ku-404-finders/finders-ai-service")
        self.docker = docker or Docker()
        self.health_timeout = health_timeout
        self.sleep, self.clock = sleep, clock

    def inspect(self, kind, name):
        values = json.loads(self.docker(kind, "inspect", name))
        if len(values) != 1:
            raise DeploymentError(f"Expected one {kind}: {name}")
        return values[0]

    def preflight(self):
        for name in (".env", ".env.ai", ".deploy.env", "compose.yaml"):
            if not (self.home / name).is_file():
                raise DeploymentError(f"Prepare {self.home / name} before enabling deployment")
        settings = read_settings(self.home / ".env.ai")
        if settings.get("FINDERS_AI_ROLLOUT_APPROVED") != "true":
            raise DeploymentError("Home operator must approve the restored DB verification in .env.ai")
        self.pg_image = validate_image(settings.get("FINDERS_PGVECTOR_IMAGE", ""))
        self.previous = read_settings(self.home / ".deploy.env")
        old_server = validate_image(self.previous.get("FINDERS_IMAGE", ""),
                                    "ghcr.io/ku-404-finders/finders-server-api", False)
        old_ai = self.previous.get("FINDERS_AI_IMAGE")
        if old_ai:
            validate_image(old_ai, "ghcr.io/ku-404-finders/finders-ai-service")
            enabled = self.previous.get("FINDERS_AI_ENABLED", "true")
            profile = self.previous.get("FINDERS_SPRING_PROFILES", "prod,features")
            if (enabled, profile) not in (("true", "prod,features"), ("false", "prod")):
                raise DeploymentError("Unsupported previous AI deployment settings")
            self.rollback_values = release_environment(old_server, old_ai, enabled == "true")
        else:
            self.rollback_values = release_environment(old_server, self.ai, False)

        server = self.inspect("container", "finders-server")
        self.project = server.get("Config", {}).get("Labels", {}).get("com.docker.compose.project", "")
        if not re.fullmatch(r"[a-z0-9][a-z0-9_-]*", self.project):
            raise DeploymentError("Cannot identify the existing Compose project")
        if not server.get("State", {}).get("Running"):
            raise DeploymentError("The existing application must be running before this release")
        if server["Image"] != self.inspect("image", old_server)["Id"]:
            raise DeploymentError("Running server differs from .deploy.env; resolve the manual deployment first")
        uploads = [mount for mount in server.get("Mounts", []) if mount.get("Destination") == "/app/uploads"]
        if len(uploads) != 1 or uploads[0].get("Type") != "bind" or Path(uploads[0]["Source"]).resolve() != self.home / "uploads":
            raise DeploymentError("Unexpected upload storage; refusing to change its path")

        db = self.inspect("container", "finders-db")
        redis = self.inspect("container", "finders-redis")
        for container in (db, redis):
            if not container.get("State", {}).get("Running") or container.get("Config", {}).get("Labels", {}).get("com.docker.compose.project") != self.project:
                raise DeploymentError("Existing DB and Redis must be running in the same Compose project")
        if db["Image"] != self.inspect("image", self.pg_image)["Id"]:
            raise DeploymentError("Prepare the approved pgvector image separately; deployment never replaces the DB")
        mounts = [mount for mount in db.get("Mounts", []) if mount.get("Destination") == "/var/lib/postgresql/data"]
        if len(mounts) != 1 or mounts[0].get("Type") != "volume" or mounts[0].get("Name") != "finders-postgres-data":
            raise DeploymentError("Unexpected PostgreSQL volume; deployment stopped")
        sql = "SELECT current_setting('server_version_num')::int / 10000, EXISTS (SELECT FROM pg_extension WHERE extname = 'vector');"
        version = self.docker("exec", "finders-db", "sh", "-c",
                              'exec psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d finders_db -Atc "$1"',
                              "sh", sql)
        if version != "17|t":
            raise DeploymentError("PostgreSQL 17 with installed vector extension is required before deployment")
        ids = self.docker("ps", "-aq", "--filter", f"label=com.docker.compose.project={self.project}",
                          "--filter", "label=com.docker.compose.service=finders-ai").split()
        if len(ids) > 1:
            raise DeploymentError("Multiple AI containers found; resolve the manual deployment first")
        if old_ai and self.rollback_values["FINDERS_AI_ENABLED"] == "true":
            if not ids or self.inspect("container", ids[0])["Image"] != self.inspect("image", old_ai)["Id"]:
                raise DeploymentError("Running AI differs from the recorded image pair")
        elif ids and self.inspect("container", ids[0]).get("State", {}).get("Running"):
            raise DeploymentError("Unrecorded running AI container; resolve the manual deployment first")

    def compose(self, env, *arguments):
        return self.docker("compose", "--project-name", self.project,
                           "--project-directory", str(self.home),
                           "--env-file", str(self.home / ".env"),
                           "--env-file", str(self.home / ".env.ai"),
                           "--env-file", str(env),
                           "-f", str(self.release / "compose.yaml"),
                           "-f", str(self.release / "compose.ai.yaml"), *arguments)

    def validate_config(self, env, values):
        config = json.loads(self.compose(env, "config", "--format", "json"))
        services = config["services"]
        expected = {"finders-db": self.pg_image, "finders-server": values["FINDERS_IMAGE"],
                    "finders-ai": values["FINDERS_AI_IMAGE"]}
        if any(services[name]["image"] != image for name, image in expected.items()):
            raise DeploymentError("Compose image overrides do not match the verified release")
        if config["volumes"]["finders-postgres-data"]["name"] != "finders-postgres-data":
            raise DeploymentError("Compose must preserve the existing DB volume")
        application = services["finders-server"]
        environment = application["environment"]
        if (environment.get("SPRING_PROFILES_ACTIVE") != values["FINDERS_SPRING_PROFILES"]
                or str(environment.get("FINDERS_AI_ENABLED")).lower() != values["FINDERS_AI_ENABLED"]):
            raise DeploymentError("Compose feature settings do not match the release")
        uploads = [mount for mount in application.get("volumes", []) if mount.get("target") == "/app/uploads"]
        if len(uploads) != 1 or uploads[0].get("type") != "bind" or Path(uploads[0]["source"]).resolve() != self.home / "uploads":
            raise DeploymentError("Compose must preserve the existing upload directory")

    def wait_healthy(self, env, services):
        deadline = self.clock() + self.health_timeout
        while self.clock() < deadline:
            statuses = []
            for service in services:
                ids = self.compose(env, "ps", "--all", "--quiet", service).split()
                if len(ids) != 1:
                    raise DeploymentError(f"Expected one running {service}")
                state = self.inspect("container", ids[0]).get("State", {})
                statuses.append(state.get("Health", {}).get("Status", "missing"))
                if not state.get("Running") or statuses[-1] in {"unhealthy", "missing"}:
                    raise DeploymentError(f"Readiness failed: {service}")
            if all(status == "healthy" for status in statuses):
                return
            self.sleep(5)
        raise DeploymentError("Application readiness timed out")

    def promote(self):
        copies = {"compose.yaml": self.release / "compose.yaml",
                  "compose.ai.yaml": self.release / "compose.ai.yaml",
                  ".deploy.rollback.env": self.rollback_env,
                  ".deploy.env": self.candidate_env}
        originals = {name: (self.home / name).read_bytes() if (self.home / name).exists() else None
                     for name in copies}
        try:
            for name, source in copies.items():
                temporary = self.home / (name + ".pending")
                shutil.copyfile(source, temporary)
                temporary.chmod(0o600)
            for name in copies:
                os.replace(self.home / (name + ".pending"), self.home / name)
        except OSError:
            for name, content in originals.items():
                target = self.home / name
                if content is None:
                    target.unlink(missing_ok=True)
                else:
                    target.write_bytes(content)
                (self.home / (name + ".pending")).unlink(missing_ok=True)
            raise

    def deploy_locked(self):
        self.preflight()
        releases = self.home / ".releases"
        releases.mkdir(mode=0o700, exist_ok=True)
        self.release = Path(tempfile.mkdtemp(prefix="release-", dir=releases))
        shutil.copyfile(self.source / "docker-compose.home.yml", self.release / "compose.yaml")
        shutil.copyfile(self.source / "docker-compose.home.ai.yml", self.release / "compose.ai.yaml")
        for name in (".deploy.env", "compose.yaml", "compose.ai.yaml"):
            if (self.home / name).exists():
                shutil.copyfile(self.home / name, self.release / ("previous-" + name.lstrip(".")))
        self.candidate_env, self.rollback_env = self.release / "candidate.env", self.release / "rollback.env"
        candidate = release_environment(self.server, self.ai)
        write_settings(self.candidate_env, candidate)
        write_settings(self.rollback_env, self.rollback_values)
        self.validate_config(self.candidate_env, candidate)
        self.validate_config(self.rollback_env, self.rollback_values)
        services = ("finders-ai", "finders-server")
        self.compose(self.candidate_env, "pull", *services)
        try:
            self.compose(self.candidate_env, "up", "-d", "--no-deps", "--no-build", *services)
            self.wait_healthy(self.candidate_env, services)
            self.promote()
        except (DeploymentError, OSError, KeyboardInterrupt) as error:
            print("Release failed; restoring the previous application configuration. "
                  "Database container/volume are preserved; applied migrations are not reverted.", file=sys.stderr)
            try:
                rollback_services = services if self.rollback_values["FINDERS_AI_ENABLED"] == "true" else ("finders-server",)
                # The previous images were verified locally; rollback needs no registry access.
                self.compose(self.rollback_env, "up", "-d", "--no-deps", "--no-build", "--pull", "never", *rollback_services)
                if rollback_services == ("finders-server",):
                    self.compose(self.rollback_env, "stop", "finders-ai")
                self.wait_healthy(self.rollback_env, rollback_services)
            except (DeploymentError, OSError) as rollback_error:
                raise DeploymentError(f"Release and automatic rollback failed. Inspect {self.release}") from rollback_error
            raise DeploymentError(f"Release failed and previous application was restored. Details: {self.release}") from error
        print(self.compose(self.candidate_env, "ps"))
        print(f"Release ready. Previous application pair: {self.home / '.deploy.rollback.env'}")

    def deploy(self):
        if not self.home.is_dir():
            raise DeploymentError("APP_HOME must already contain the running deployment")
        with (self.home / ".deployment.lock").open("a") as lock:
            try:
                fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except BlockingIOError as error:
                raise DeploymentError("Another home deployment is already running") from error
            self.deploy_locked()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--app-home", required=True)
    parser.add_argument("--server-image", required=True)
    parser.add_argument("--ai-image", required=True)
    args = parser.parse_args()
    try:
        HomeDeployment(args.app_home, Path(__file__).resolve().parents[1],
                       args.server_image, args.ai_image).deploy()
    except (DeploymentError, OSError, ValueError, KeyError) as error:
        print(str(error), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
