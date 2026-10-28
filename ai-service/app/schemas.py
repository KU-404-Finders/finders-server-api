from typing import List, Optional

from pydantic import BaseModel, ConfigDict, Field, StrictStr, field_validator


class TextAttributeRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    texts: List[StrictStr] = Field(min_length=1)

    @field_validator("texts")
    @classmethod
    def nonblank(cls, values):
        if any(not text.strip() for text in values):
            raise ValueError("Text items must not be blank")
        return values


class RawEntity(BaseModel):
    label: str
    text: str
    start: int
    end: int
    confidence: float = Field(ge=0, le=1, allow_inf_nan=False)


class NormalizedTag(BaseModel):
    attribute: str
    value: str
    # Highest GLiNER span confidence among the entities merged into this tag (dictionary confidence for
    # place_room). Spring only grants the identifying-attribute bonus when both sides are confident.
    confidence: Optional[float] = Field(default=None, ge=0, le=1, allow_inf_nan=False)


class TextAttributeResult(BaseModel):
    raw_entities: List[RawEntity]
    normalized_tags: List[NormalizedTag]


class TextAttributeResponse(BaseModel):
    model: str
    revision: str
    schema_version: str
    normalization_version: str
    input_version: str
    results: List[TextAttributeResult]


class ImageEmbeddingResponse(BaseModel):
    model: str
    revision: str
    dimension: int
    encoding_version: str
    embedding: List[float]
