TEXT_MODEL = "fastino/gliner2-multi-v1"
TEXT_REVISION = "ce747d79a8e362d3dee0b0b26d1201f7f1a8615a"
SCHEMA_VERSION = "physical-attributes-v1"
NORMALIZATION_VERSION = "gliner-campus-v3"
INPUT_VERSION = "title-newline-content-v1"
TEXT_THRESHOLD = 0.5
LABEL_MAP = {
    "사물": "object", "브랜드": "brand", "제품 모델": "model",
    "색상": "color", "재질": "material", "문구": "marking",
    "무늬 또는 모양": "shape", "손상": "damage", "부위 또는 부속품": "part",
    "수량": "count", "연결 방식": "connectivity", "기능": "function", "내용물": "contents",
}
IMAGE_MODEL = "facebook/dinov2-base"
IMAGE_REVISION = "f9e44c814b77203eaa57a6bdbbd535f21ede1415"
IMAGE_DIMENSION = 768
IMAGE_ENCODING_VERSION = "dinov2-exif-rgb-bit224-cls-l2-v1"
