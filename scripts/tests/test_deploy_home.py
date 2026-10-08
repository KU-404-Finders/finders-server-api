import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch


SCRIPT = Path(__file__).resolve().parents[1] / "deploy_home.py"
SPEC = importlib.util.spec_from_file_location("deploy_home", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)
SERVER = "ghcr.io/ku-404-finders/finders-server-api"
AI = "ghcr.io/ku-404-finders/finders-ai-service"
OLD_SERVER = SERVER + ":" + "1" * 40
OLD_AI = AI + "@sha256:" + "2" * 64
NEW_SERVER = SERVER + "@sha256:" + "3" * 64
NEW_AI = AI + "@sha256:" + "4" * 64
PG = "pgvector/pgvector@sha256:" + "5" * 64


class FakeDocker:
    def __init__(self, home, has_ai):
        self.home, self.has_ai = home, has_ai
        self.calls = []
        self.phase = "original"
        self.failure = None
        self.version = "17|t"
        self.images = {OLD_SERVER: "old-server", OLD_AI: "old-ai", NEW_SERVER: "new-server",
                       NEW_AI: "new-ai", PG: "pg"}
        self.containers = {
            "finders-server": self.container("old-server"),
            "finders-db": self.container("pg"),
            "finders-redis": self.container("redis"),
        }
        self.containers["finders-server"]["Mounts"] = [{"Destination": "/app/uploads", "Type": "bind", "Source": str(home / "uploads")}]
        self.containers["finders-db"]["Mounts"] = [{"Destination": "/var/lib/postgresql/data", "Type": "volume", "Name": "finders-postgres-data"}]
        if has_ai:
            self.containers["ai-id"] = self.container("old-ai")

    @staticmethod
    def container(image):
        return {"Image": image, "State": {"Running": True, "Health": {"Status": "healthy"}},
                "Config": {"Labels": {"com.docker.compose.project": "finders"}}}

    def __call__(self, *args):
        self.calls.append(args)
        if args[0] == "image":
            return json.dumps([{"Id": self.images[args[2]]}])
        if args[0] == "container":
            value = self.containers[args[2]]
            if self.phase == "candidate" and self.failure == "readiness" and args[2] == "ai-id":
                value = {**value, "State": {"Running": True, "Health": {"Status": "unhealthy"}}}
            return json.dumps([value])
        if args[0] == "exec":
            return self.version
        if args[0] == "ps":
            return "ai-id" if self.has_ai else ""
        if args[0] != "compose":
            raise AssertionError(args)
        env_paths = [Path(args[index + 1]) for index, value in enumerate(args) if value == "--env-file"]
        env = env_paths[-1]
        values = MODULE.read_settings(env)
        command_index = max(index + 2 for index, value in enumerate(args) if value == "-f")
        command = args[command_index:]
        if command[0] == "config":
            return json.dumps({"services": {"finders-server": {"image": values["FINDERS_IMAGE"],
                                            "environment": {"SPRING_PROFILES_ACTIVE": values["FINDERS_SPRING_PROFILES"],
                                                            "FINDERS_AI_ENABLED": values["FINDERS_AI_ENABLED"]},
                                            "volumes": [{"target": "/app/uploads", "type": "bind", "source": str(self.home / "uploads")}]},
                                            "finders-ai": {"image": values["FINDERS_AI_IMAGE"]},
                                            "finders-db": {"image": PG}},
                               "volumes": {"finders-postgres-data": {"name": "finders-postgres-data"}}})
        if command[0] == "pull":
            if self.failure == "pull":
                raise MODULE.DeploymentError("Registry unavailable")
            return ""
        if command[0] == "up":
            self.phase = "candidate" if env.name == "candidate.env" else "rollback"
            self.containers["finders-server"]["Image"] = self.images[values["FINDERS_IMAGE"]]
            if "finders-ai" in command:
                self.containers["ai-id"] = self.container(self.images[values["FINDERS_AI_IMAGE"]])
                self.has_ai = True
            if self.phase == "candidate" and self.failure == "partial-up":
                raise MODULE.DeploymentError("Docker interrupted after one service started")
            return ""
        if command[0] == "stop":
            self.containers["ai-id"]["State"]["Running"] = False
            return ""
        if command[0] == "ps":
            if command[-1] == "finders-ai":
                return "ai-id"
            if command[-1] == "finders-server":
                return "finders-server"
            return "healthy"
        raise AssertionError(command)


class HomeDeploymentTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.home, self.source = self.root / "home", self.root / "source"
        self.home.mkdir()
        self.source.mkdir()
        (self.home / "uploads").mkdir()
        (self.home / "uploads" / "keep.jpg").write_bytes(b"user upload")
        (self.home / ".env").write_text("POSTGRES_PASSWORD=keep-private\n")
        (self.home / ".env.ai").write_text("FINDERS_AI_ROLLOUT_APPROVED=true\nFINDERS_PGVECTOR_IMAGE=" + PG + "\n")
        (self.home / "compose.yaml").write_text("original compose\n")
        (self.home / "compose.ai.yaml").write_text("original ai compose\n")
        (self.source / "docker-compose.home.yml").write_text("new compose\n")
        (self.source / "docker-compose.home.ai.yml").write_text("new ai compose\n")

    def create(self, has_ai=True):
        original = {"FINDERS_IMAGE": OLD_SERVER}
        if has_ai:
            original = MODULE.release_environment(OLD_SERVER, OLD_AI)
        MODULE.write_settings(self.home / ".deploy.env", original)
        self.saved = {name: (self.home / name).read_bytes()
                      for name in (".env", ".env.ai", ".deploy.env", "compose.yaml", "compose.ai.yaml", "uploads/keep.jpg")}
        self.docker = FakeDocker(self.home, has_ai)
        self.deployment = MODULE.HomeDeployment(self.home, self.source, NEW_SERVER, NEW_AI, self.docker)
        return self.deployment

    def assert_preserved(self):
        for name, value in self.saved.items():
            self.assertEqual((self.home / name).read_bytes(), value, name)

    def assert_no_runtime_mutation(self):
        self.assertFalse(any(call[0] == "compose" and any(value in call for value in ("up", "pull", "stop"))
                             for call in self.docker.calls))

    def test_success_promotes_only_after_both_services_are_ready(self):
        self.create().deploy()
        self.assertEqual(MODULE.read_settings(self.home / ".deploy.env"), MODULE.release_environment(NEW_SERVER, NEW_AI))
        self.assertEqual(MODULE.read_settings(self.home / ".deploy.rollback.env"), MODULE.release_environment(OLD_SERVER, OLD_AI))
        for name in (".env", ".env.ai", "uploads/keep.jpg"):
            self.assertEqual((self.home / name).read_bytes(), self.saved[name])
        self.assertEqual(self.docker.containers["finders-db"]["Image"], "pg")
        self.assertEqual((self.home / "compose.yaml").read_text(), "new compose\n")

    def test_all_compose_operations_use_same_project_two_files_and_three_env_files(self):
        self.create().deploy()
        commands = [call for call in self.docker.calls if call[0] == "compose"]
        for call in commands:
            self.assertEqual(call.count("-f"), 2)
            self.assertEqual(call.count("--env-file"), 3)
            self.assertEqual(call[call.index("--project-name") + 1], "finders")
            self.assertEqual(call[call.index("--project-directory") + 1], str(self.home.resolve()))
            if "up" in call:
                self.assertIn("--no-deps", call)
            if "pull" in call or "up" in call:
                self.assertNotIn("finders-db", call)
                self.assertNotIn("finders-redis", call)

    def test_missing_operator_approval_cannot_reach_docker(self):
        deploy = self.create()
        (self.home / ".env.ai").write_text("FINDERS_PGVECTOR_IMAGE=" + PG)
        with self.assertRaisesRegex(MODULE.DeploymentError, "operator"):
            deploy.deploy()
        self.assertEqual(self.docker.calls, [])

    def test_unprepared_db_image_is_rejected_without_replacing_it(self):
        deploy = self.create()
        self.docker.containers["finders-db"]["Image"] = "plain-postgres"
        with self.assertRaisesRegex(MODULE.DeploymentError, "never replaces"):
            deploy.deploy()
        self.assert_preserved()
        self.assert_no_runtime_mutation()

    def test_pg_version_and_vector_extension_are_required(self):
        for version in ("17|f", "18|t"):
            with self.subTest(version=version):
                deploy = self.create()
                self.docker.version = version
                with self.assertRaisesRegex(MODULE.DeploymentError, "PostgreSQL 17"):
                    deploy.deploy()
                self.assert_preserved()
                self.assert_no_runtime_mutation()

    def test_pgvector_check_targets_the_application_database(self):
        self.create().deploy()
        psql = [call for call in self.docker.calls if call[0] == "exec"][0]
        self.assertIn("-d finders_db", psql[4])
        self.assertNotIn("$POSTGRES_DB", psql[4])

    def test_unexpected_database_volume_is_rejected(self):
        deploy = self.create()
        self.docker.containers["finders-db"]["Mounts"][0]["Name"] = "other-project-data"
        with self.assertRaisesRegex(MODULE.DeploymentError, "volume"):
            deploy.deploy()
        self.assert_no_runtime_mutation()

    def test_unrecorded_server_image_is_rejected(self):
        deploy = self.create()
        self.docker.containers["finders-server"]["Image"] = "manual-image"
        with self.assertRaisesRegex(MODULE.DeploymentError, "manual deployment"):
            deploy.deploy()
        self.assert_no_runtime_mutation()

    def test_changed_upload_path_is_rejected(self):
        deploy = self.create()
        self.docker.containers["finders-server"]["Mounts"][0]["Source"] = "/somewhere/else"
        with self.assertRaisesRegex(MODULE.DeploymentError, "upload storage"):
            deploy.deploy()
        self.assert_no_runtime_mutation()

    def test_registry_failure_preserves_recorded_release_and_running_images(self):
        deploy = self.create()
        self.docker.failure = "pull"
        with self.assertRaisesRegex(MODULE.DeploymentError, "Registry"):
            deploy.deploy()
        self.assert_preserved()
        self.assertEqual(self.docker.phase, "original")

    def test_readiness_failure_restores_previous_pair_without_registry(self):
        deploy = self.create()
        self.docker.failure = "readiness"
        with self.assertRaisesRegex(MODULE.DeploymentError, "previous application was restored"):
            deploy.deploy()
        self.assert_preserved()
        self.assertEqual(self.docker.containers["finders-server"]["Image"], "old-server")
        self.assertEqual(self.docker.containers["ai-id"]["Image"], "old-ai")
        rollback_up = [call for call in self.docker.calls if "up" in call][-1]
        self.assertIn("never", rollback_up)
        self.assertNotIn("finders-db", rollback_up)

    def test_first_activation_failure_restores_prod_and_stops_new_ai(self):
        deploy = self.create(has_ai=False)
        self.docker.failure = "readiness"
        with self.assertRaisesRegex(MODULE.DeploymentError, "previous application was restored"):
            deploy.deploy()
        self.assert_preserved()
        self.assertEqual(MODULE.read_settings(deploy.rollback_env), MODULE.release_environment(OLD_SERVER, NEW_AI, False))
        self.assertEqual(self.docker.containers["finders-server"]["Image"], "old-server")
        self.assertFalse(self.docker.containers["ai-id"]["State"]["Running"])
        self.assertEqual(self.docker.containers["finders-db"]["Image"], "pg")

    def test_partial_up_failure_also_rolls_back(self):
        deploy = self.create()
        self.docker.failure = "partial-up"
        with self.assertRaisesRegex(MODULE.DeploymentError, "previous application was restored"):
            deploy.deploy()
        self.assert_preserved()
        self.assertEqual(self.docker.containers["finders-server"]["Image"], "old-server")

    def test_promotion_failure_restores_files_and_running_pair(self):
        deploy = self.create()
        actual_replace = MODULE.os.replace
        def fail_one_replace(source, destination):
            if str(destination).endswith("compose.ai.yaml"):
                raise OSError("simulated disk failure")
            return actual_replace(source, destination)
        with patch.object(MODULE.os, "replace", side_effect=fail_one_replace):
            with self.assertRaisesRegex(MODULE.DeploymentError, "previous application was restored"):
                deploy.deploy()
        self.assert_preserved()
        self.assertEqual(self.docker.containers["finders-server"]["Image"], "old-server")

    def test_environment_file_values_are_never_executed(self):
        deploy = self.create()
        marker = self.root / "must-not-exist"
        (self.home / ".env.ai").write_text("FINDERS_AI_ROLLOUT_APPROVED=$(touch " + str(marker) + ")")
        with self.assertRaisesRegex(MODULE.DeploymentError, "literal values"):
            deploy.deploy()
        self.assertFalse(marker.exists())
        self.assertEqual(self.docker.calls, [])

    def test_image_tags_are_not_accepted_as_new_release(self):
        with self.assertRaises(MODULE.DeploymentError):
            MODULE.HomeDeployment(self.home, self.source, SERVER + ":latest", NEW_AI)


if __name__ == "__main__":
    unittest.main()
