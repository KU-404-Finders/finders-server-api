from typing import Literal, Optional

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore", case_sensitive=False)

    model_device: Literal["cpu", "cuda", "mps"] = "cpu"
    model_cpu_threads: int = Field(default=4, ge=1, le=64)
    model_cache_dir: Optional[str] = None
    model_local_files_only: bool = True
    text_model_path: Optional[str] = None
    image_model_path: Optional[str] = None
    max_text_batch_size: int = Field(default=16, ge=1, le=64)
    max_text_characters: int = Field(default=8000, ge=1, le=100_000)
    max_encoder_tokens: int = Field(default=2048, ge=128, le=8192)
    max_image_bytes: int = Field(default=10 * 1024 * 1024, ge=1)
    max_image_pixels: int = Field(default=40_000_000, ge=256)
