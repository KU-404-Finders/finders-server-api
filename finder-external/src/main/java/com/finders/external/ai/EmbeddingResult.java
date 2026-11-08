package com.finders.external.ai;

/** A normalized vector and the exact compatible encoding identity. */
public record EmbeddingResult(String model, String revision, String encodingVersion, double[] vector) {
    public static final int DIMENSION = 768;
    public static final double NORM_TOLERANCE = 1e-4;

    public EmbeddingResult {
        if (model == null || model.isBlank() || revision == null || revision.isBlank()
                || encodingVersion == null || encodingVersion.isBlank()) {
            throw new AiInferenceException("AI 임베딩 모델 버전 정보가 없습니다.");
        }
        if (vector == null || vector.length != DIMENSION) {
            throw new AiInferenceException("AI 임베딩은 768차원이어야 합니다.");
        }
        vector = vector.clone();
        double normSquared = 0;
        for (double value : vector) {
            if (!Double.isFinite(value)) {
                throw new AiInferenceException("AI 임베딩에 유한하지 않은 값이 있습니다.");
            }
            normSquared += value * value;
        }
        if (!Double.isFinite(normSquared) || Math.abs(Math.sqrt(normSquared) - 1) > NORM_TOLERANCE) {
            throw new AiInferenceException("AI 임베딩은 유한한 L2 단위 벡터여야 합니다.");
        }
    }

    @Override
    public double[] vector() { return vector.clone(); }
}
