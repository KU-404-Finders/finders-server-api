"""Normalize comparison tags without rewriting raw GLiNER entities."""
import re
import unicodedata

from app.campus_places import detect_places, entity_is_place

COLOR_GROUPS = {
    "black": ["검정", "검정색", "검은", "검은색", "까만", "까만색", "흑색", "블랙", "black"],
    "white": ["흰", "흰색", "하얀", "하얀색", "하양", "백색", "화이트", "white"],
    "blue": ["파란", "파란색", "파랑", "청색", "푸른", "푸른색", "블루", "blue"],
    "red": ["빨간", "빨간색", "빨강", "붉은", "붉은색", "적색", "레드", "red"],
    "yellow": ["노란", "노란색", "노랑", "황색", "옐로", "옐로우", "yellow"],
    "green": ["초록", "초록색", "녹색", "그린", "green"],
    "purple": ["보라", "보라색", "퍼플", "purple"],
    "magenta": ["자주", "자주색", "마젠타", "magenta"],
    "lavender": ["라벤더", "라벤더색", "lavender"],
    "gray": ["회색", "그레이", "gray", "grey"],
    "brown": ["갈색", "밤색", "브라운", "brown"],
    "pink": ["분홍", "분홍색", "핑크", "pink"],
    "orange": ["주황", "주황색", "오렌지색", "orange"],
    "navy": ["남색", "네이비", "navy"],
    "beige": ["베이지", "베이지색", "beige"],
    "silver": ["은색", "실버", "silver"],
    "gold": ["금색", "골드", "gold"],
    "transparent": ["투명", "투명색", "transparent", "clear"],
}
COLORS = {word: canonical for canonical, values in COLOR_GROUPS.items() for word in values}
PARTICLES = {"이", "가", "을", "를", "은", "는", "도", "만", "과", "와", "에", "에서", "으로", "로", "랑", "이랑", "하고", "의", "에게", "한테", "께", "부터", "까지", "보다", "처럼", "마다", "조차", "마저", "이나", "라도", "이라도"}
DIRECTIONS = {"앞", "뒤", "옆", "아래", "위", "뒤쪽", "앞쪽", "왼쪽", "오른쪽", "근처", "주변"}
ROOM_OR_FLOOR = re.compile(r"(?:(?:지하|b)?\d+층|\d{3,5}호(?:실)?)$")
COUNT = re.compile(r"(?:\d+(?:개|쌍|짝|벌|켤레|장|대|권|줄)|하나|둘|셋|한개|두개|세개|한쌍|한짝)")


def base(text):
    return " ".join(unicodedata.normalize("NFKC", text).casefold().split())


def trim_particles(text, mecab):
    # POS alone is unsafe: Mecab can analyse 키링 as 키/NNG + 링/JKO.
    # Require an explicit suffix allowlist, particle POS and a nonempty stem.
    text = base(text)
    tokens = mecab.parse(text)
    while tokens:
        last = tokens[-1]
        if not (last.feature.pos.startswith("J") and last.surface in PARTICLES
                and 0 < last.span.start < len(text)
                and text[last.span.start:] == last.surface):
            break
        text = text[:last.span.start].rstrip()
        tokens = mecab.parse(text)
    if len(tokens) >= 2 and tokens[-2].feature.pos == "VCP" and tokens[-1].feature.pos == "EC":
        text = text[:tokens[-2].span.start].rstrip()
    return text


def _entity_span(entity, source_text):
    """Use exact offsets or a unique source occurrence; never infer an ambiguous span."""
    start, end = entity.get("start"), entity.get("end")
    if (type(start) is int and type(end) is int and 0 <= start < end <= len(source_text)
            and source_text[start:end] == entity["text"]):
        return start, end
    first = source_text.find(entity["text"])
    if first >= 0 and source_text.find(entity["text"], first + 1) < 0:
        return first, first + len(entity["text"])
    return None


def _literal_marking(entity, source_text):
    """Preserve quoted/uncertain markings; NYC가 적혀 has a grammatical particle."""
    if entity["label"] != "marking":
        return False
    if not source_text:
        return True
    span = _entity_span(entity, source_text)
    if span is None:
        return True
    start, end = span
    quote_pairs = [("'", "'"), ('"', '"'), ("‘", "’"), ("“", "”"), ("「", "」"), ("『", "』")]
    for opening, closing in quote_pairs:
        pattern = re.escape(opening) + "[^" + re.escape(closing) + "\r\n]*" + re.escape(closing)
        for quoted in re.finditer(pattern, source_text):
            if quoted.start() + 1 <= start and end <= quoted.end() - 1:
                return True
    return bool(re.match(r"\s*(?:이?라고|이라는|라는|이라\s|라\s)", source_text[end:]))


def _generic_location(entity, compact, source_text):
    """Require an explicit floor/room phrase and locative context, not a model code."""
    if not source_text or not ROOM_OR_FLOOR.fullmatch(compact):
        return False
    span = _entity_span(entity, source_text)
    if span is None:
        return False
    start, end = span
    return bool(re.match(
        r"(?:(?:지하\s*|b\s*)?\d+\s*층|\d{3,5}\s*호(?:실)?)\s*"
        r"(?:에서|에(?=\s|$)|으로|로(?=\s)|복도|강의실|화장실|계단|엘리베이터|앞|옆|근처)",
        source_text[start:end + 24], re.IGNORECASE,
    ))


def clean_entity(entity, mecab, source_text=None, *, places=None):
    if "\n" in entity["text"] or "\r" in entity["text"]:
        return None, "cross_line_span"
    literal = _literal_marking(entity, source_text)
    value = base(entity["text"]) if literal else trim_particles(entity["text"], mecab)
    compact = value.replace(" ", "")
    label = entity["label"]
    if not value:
        return None, "empty_after_normalization"
    # Context preserves product codes and room names printed on an item.
    if entity_is_place(entity, source_text or "", mentions=places):
        return None, "campus_place_context"
    if _generic_location(entity, compact, source_text):
        return None, "generic_location_context"
    if compact in DIRECTIONS and not literal:
        return None, "standalone_direction"
    if label == "color":
        if compact not in COLORS:
            return None, "unrecognized_color"
        return (label, COLORS[compact]), None
    if compact in COLORS and not literal:
        return None, "color_under_noncolor_label"
    if label == "count" and not COUNT.fullmatch(compact):
        return None, "not_a_physical_count"
    return (label, compact), None


def normalize_tags_with_audit(entities, mecab, source_text=None):
    """Return tags and reasons without I/O; entity indexes preserve input order."""
    places = detect_places(source_text) if source_text else None
    sources = {}
    dropped, changes = [], []
    for index, entity in enumerate(entities):
        tag, reason = clean_entity(entity, mecab, source_text, places=places)
        if tag is None:
            dropped.append({"entity_index": index, "text": entity["text"],
                            "attribute": entity["label"], "reason": reason})
            continue
        sources.setdefault(tag, []).append(index)
        if tag[1] != base(entity["text"]).replace(" ", ""):
            changes.append({"entity_index": index, "from": entity["text"],
                            "attribute": tag[0], "to": tag[1], "reason": "canonical_value"})
    tags = []
    for label, value in sorted(sources):
        tag = {"attribute": label, "value": value}
        confidences = [entities[i]["confidence"] for i in sources[(label, value)]
                       if isinstance(entities[i].get("confidence"), (int, float))]
        if confidences:
            tag["confidence"] = float(max(confidences))
        tags.append(tag)
    merges = [{"attribute": label, "value": value, "entity_indexes": sources[(label, value)]}
              for label, value in sorted(sources) if len(sources[(label, value)]) > 1]
    tags.extend(place_room_tags(places))
    return {"normalized_tags": tags, "dropped": dropped, "merges": merges, "changes": changes}


def place_room_tags(places):
    """Event places with both a resolved building and a room become `place_room` tags (v4).

    A building alone is already covered by the location score, so it is not emitted;
    printed/product/affiliation mentions ("공C352 로고") are not where the item was.
    """
    values = {}
    for mention in places or []:
        if mention.get("role") != "event" or not mention.get("canonical_building") or not mention.get("room"):
            continue
        room = f"{mention.get('wing') or ''}{mention['room']}".upper()
        value = f"{mention['canonical_building']}:{room}"
        confidence = float(mention.get("confidence", 1.0))
        values[value] = max(values.get(value, 0.0), confidence)
    return [{"attribute": "place_room", "value": value, "confidence": values[value]} for value in sorted(values)]


def normalize_tags(entities, mecab, source_text=None):
    return normalize_tags_with_audit(entities, mecab, source_text)["normalized_tags"]
