from __future__ import annotations

import math
from numbers import Real
from typing import Iterable, List, Sequence

from app.errors import ModelUnavailableError


def l2_normalize(values: Iterable[float]) -> List[float]:
    raw = list(values)
    if any(isinstance(value, bool) or not isinstance(value, Real) for value in raw):
        raise ModelUnavailableError("Embedding model returned non-numeric values.")
    vector = [float(value) for value in raw]
    if not vector or any(not math.isfinite(value) for value in vector):
        raise ModelUnavailableError("Embedding model returned non-finite values.")
    norm = math.hypot(*vector)
    if not math.isfinite(norm) or norm <= 0.0:
        raise ModelUnavailableError("Embedding model returned a zero vector.")
    return [value / norm for value in vector]


def validate_vector(values: Sequence[float], dimension: int) -> List[float]:
    if len(values) != dimension:
        raise ModelUnavailableError(
            "Embedding model returned an unexpected vector dimension."
        )
    normalized = l2_normalize(values)
    if len(normalized) != dimension:
        raise ModelUnavailableError("Embedding vector validation failed.")
    return normalized


def validate_vectors(
    vectors: Sequence[Sequence[float]], expected_count: int, dimension: int
) -> List[List[float]]:
    if len(vectors) != expected_count:
        raise ModelUnavailableError(
            "Embedding model returned an unexpected number of vectors."
        )
    return [validate_vector(vector, dimension) for vector in vectors]
