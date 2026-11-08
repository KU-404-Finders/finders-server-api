"""Recognize campus places using original source offsets and a versioned dictionary.

Floor bounds are advisory because the source includes defaulted building levels.
"""
from __future__ import annotations

import json
import re
from pathlib import Path
from typing import Any

DICTIONARY = json.loads((Path(__file__).parent / "data" / "konkuk_campus_v1.json").read_text())
DICTIONARY_VERSION = DICTIONARY["version"]
_BUILDINGS = {b["name"]: b for b in DICTIONARY["buildings"]}
_CANONICAL = [
    {"alias": name, "canonical_building": name, "candidate_buildings": [name],
     "status": "canonical", "provenance": ["server_campus_snapshot"],
     "evidence_post_indexes": [], "needs_review": False}
    for name in _BUILDINGS
]
_ENTRIES = sorted(_CANONICAL + DICTIONARY["aliases"], key=lambda e: -len(e["alias"]))
_ALIAS_PATTERN = re.compile("|".join(re.escape(e["alias"]) for e in _ENTRIES), re.IGNORECASE)
_ENTRY_BY_ALIAS = {e["alias"].casefold(): e for e in _ENTRIES}
_ENGINEERING = re.compile(
    r"(?:공학관|공과대|공대|공학|공)\s*(?P<wing>[ABC])\s*(?:동|관)?"
    r"\s*(?:(?P<room>\d{3,5})(?!\d))?(?:호(?:실)?)?", re.IGNORECASE,
)
_BARE_ROOM = re.compile(r"(?<![A-Za-z가-힣0-9])(?P<wing>[ABC])\s*(?P<room>\d{3,5})(?:호(?:실)?)?(?!\d)", re.IGNORECASE)
_SUFFIX = re.compile(
    r"(?:\s*(?:(?:지하\s*(?P<basement>\d+)|B\s*(?P<basement_b>\d+)|(?P<floor>\d+))\s*층))?"
    r"(?:\s*(?P<room>\d{3,5})(?!\d)\s*(?:호(?:실)?)?)?", re.IGNORECASE,
)
_RIGHT_BOUNDARY = re.compile(r"^(?:에서|에서는|에|으로|로|의|은|는|이|가|을|를|과|와|이나|랑|쪽|앞|뒤|옆|내|근처|부근|부터|까지|이라고|라고|이란|라는|입니다|이다|하고)")
_LOCATIVE = re.compile(r"^\s*(?:에서|에(?:서)?|으로|로(?:\s|[가-힣])|쪽|앞|뒤|옆|내(?:부)?|근처|부근|사이|주변|입구|출구|행정실|강의실|분실함|복도|계단|엘베|엘리베이터|화장실|경비실|주차장|지하|[0-9]+층|가는|~|-)")
# Discourse references need stronger cues than a bare model-like identifier.
_ROOM_LOCATION_CONTEXT = re.compile(
    r"^\s*(?:에서|에(?=$|[\s.,!?]|서)|(?:앞|옆|뒤)(?=$|[\s.,!?]|에)|"
    r"근처|부근|강의실|호실|복도|분실함|분실물\s*(?:선반|보관함))"
)
_PRODUCT_RELATION = re.compile(
    r"^\s*(?:에|과|와)?\s*(?:호환|장착|연결|맞는|지원|칩셋|메인보드|마더보드|모델|제품\s*코드)"
)
_PRINTED = re.compile(
    r'''^\s*["'“”‘’]*\s*(?:(?:이)?(?:라고|란|라는)|이|가|을|를|의)?\s*(?:적[혀힌]|쓰[여인]|써[진져]|새[겨긴]|인쇄|그[려린]|문구|글자|문양|로고|각인|프린트|스티커)'''
)
_AFFILIATION = re.compile(r"^\s*(?:관생증|출입증|학생증|카드|소속|학생|\d{2}(?:학번|\s*(?:남|여)))")
_EVENT_WORD = re.compile(r"분실|습득|잃어|떨어|두고|놓고|주웠|찾았|찾습|수업|맡겨|돌아다|경로|루트|건물")


def _left_boundary(text: str, start: int) -> bool:
    return start == 0 or not (text[start - 1].isalnum() or text[start - 1] == "_")


def _right_boundary(text: str, end: int) -> bool:
    return end == len(text) or not text[end].isalnum() or text[end].isdigit() or bool(_RIGHT_BOUNDARY.match(text[end:]))


def _role(text: str, start: int, end: int, entry: dict, structural: bool) -> str:
    # A later "NYC 로고" must not turn "공C352에서" into a printed place name.
    after = text[end:end + 45]
    before = text[max(0, start - 40):start]
    if _PRINTED.match(after) or re.search(r'''(?:문구|각인|로고)\s*[:：]?\s*["'“‘]?\s*$''', before):
        return "marking"
    if re.search(r'''(?:제품\s*모델(?:명)?|모델(?:명)?|제품명)(?:은|는|이|가)?\s*[:：]?\s*["'“‘]?\s*$''', before):
        return "product"
    if re.match(r"^\s*(?:모델(?:명)?|제품\s*코드)", after):
        return "product"
    if _AFFILIATION.match(after) and not structural:
        return "affiliation"
    if _LOCATIVE.match(after) or structural:
        return "event"
    if entry["status"] == "canonical" or entry["status"] in {"user_confirmed", "observed_alias"}:
        return "event"
    # Ambiguous aliases require local event context before filtering.
    if _EVENT_WORD.search(text[max(0, start - 20):min(len(text), end + 24)]):
        return "event"
    return "uncertain"


def _room_floor(room: str | None, wing: str | None) -> tuple[int | None, str]:
    if room is None:
        return None, "not_specified"
    if wing == "A":
        if len(room) < 4 or not room.startswith("1"):
            return None, "unsupported_engineering_a_room"
        digits = room[1:-2]
    else:
        digits = room[:-2]
    floor = int(digits) if digits else 0
    return (floor, "derived_from_room") if floor > 0 else (None, "unknown_room_floor")


def _floor_validation(building: str | None, floor: int | None, rule: str) -> str:
    if floor is None:
        return rule
    if building is None:
        return "building_unresolved"
    reference = _BUILDINGS[building]
    if floor < 0:
        count = reference["recorded_basement_floors"]
        return "within_recorded_range" if count and -floor <= count else "basement_not_confirmed_by_reference"
    if reference["floor_reference_quality"] == "possibly_defaulted":
        return "reference_may_be_defaulted"
    return "within_recorded_range" if floor <= reference["recorded_above_ground_floors"] else "outside_recorded_range"


def _make(text: str, start: int, end: int, entry: dict, *, wing: str | None = None,
          room: str | None = None, explicit_floor: int | None = None, rule: str | None = None) -> dict[str, Any]:
    derived, floor_rule = _room_floor(room, wing)
    floor = explicit_floor if explicit_floor is not None else derived
    if explicit_floor is not None:
        floor_rule = "explicit_floor"
    validation = _floor_validation(entry["canonical_building"], floor, floor_rule)
    if explicit_floor is not None and derived is not None and explicit_floor != derived:
        validation = "explicit_floor_conflicts_with_room"
    confidence = 1.0 if entry["status"] in {"canonical", "user_confirmed"} else 0.9 if entry["status"] == "observed_alias" else 0.6
    return {
        "text": text[start:end], "start": start, "end": end,
        "canonical_building": entry["canonical_building"],
        "candidate_buildings": entry["candidate_buildings"],
        "wing": wing, "room": room, "floor": floor,
        "floor_rule": floor_rule, "floor_validation": validation,
        "role": _role(text, start, end, entry, bool(room or explicit_floor is not None or wing)),
        "confidence": confidence, "confidence_basis": "heuristic_rule_strength_not_probability", "alias_status": entry["status"],
        "needs_review": entry.get("needs_review", False) or validation in {
            "outside_recorded_range", "explicit_floor_conflicts_with_room", "unsupported_engineering_a_room"},
        "provenance": entry["provenance"] + ([rule] if rule else []),
        "evidence_post_indexes": entry.get("evidence_post_indexes", []),
        "dictionary_version": DICTIONARY_VERSION,
    }


def detect_places(text: str) -> list[dict[str, Any]]:
    """Return mentions for audit; only role='event' is excluded from comparison tags.

    Recognition does not validate map coordinates or floors.
    """
    if not text:
        return []
    mentions = []
    engineering = _ENTRY_BY_ALIAS["공학관"]
    for match in _ENGINEERING.finditer(text):
        end = len(text[:match.end()].rstrip())
        room = match["room"]
        explicit_floor = None
        if room is None:
            suffix = _SUFFIX.match(text, end)
            basement = suffix["basement"] or suffix["basement_b"]
            explicit_floor = -int(basement) if basement else int(suffix["floor"]) if suffix["floor"] else None
            room, end = suffix["room"], suffix.end()
        if _left_boundary(text, match.start()) and _right_boundary(text, end):
            mentions.append(_make(text, match.start(), end, engineering,
                                  wing=match["wing"].upper(), room=room, explicit_floor=explicit_floor,
                                  rule="user_confirmed:engineering_room"))
    for match in _ALIAS_PATTERN.finditer(text):
        if not _left_boundary(text, match.start()) or not _right_boundary(text, match.end()):
            continue
        entry = _ENTRY_BY_ALIAS[match[0].casefold()]
        suffix = _SUFFIX.match(text, match.end())
        basement = suffix["basement"] or suffix["basement_b"]
        explicit_floor = -int(basement) if basement else int(suffix["floor"]) if suffix["floor"] else None
        mentions.append(_make(text, match.start(), suffix.end(), entry, room=suffix["room"], explicit_floor=explicit_floor))
    # Bare codes cannot become anchors for subsequent codes.
    explicit_places = tuple(mentions)
    for match in _BARE_ROOM.finditer(text):
        if not _right_boundary(text, match.end()):
            continue
        if any(m["start"] <= match.start() and match.end() <= m["end"] for m in mentions):
            continue
        # Bare codes require classroom context or a matching prior wing plus
        # local location cues; product/marking cues must remain protected.
        before = text[max(0, match.start() - 24):match.start()]
        after = text[match.end():match.end() + 45]
        immediate = bool(re.search(r"(?:공학관|공과대|공대)\s*$", before) or re.match(r"\s*(?:강의실|호실)", after))
        anchor = None
        if not immediate and _ROOM_LOCATION_CONTEXT.match(after) and not _PRODUCT_RELATION.match(after):
            previous = [m for m in explicit_places if m["role"] == "event" and m["end"] <= match.start()]
            wings = [m for m in previous if m["canonical_building"] == "공학관" and m["wing"]]
            if wings:
                latest_wing = max(wings, key=lambda m: m["end"])
                changed_building = any(m["start"] >= latest_wing["end"] and m["canonical_building"] not in {None, "공학관"} for m in previous)
                if latest_wing["wing"] == match["wing"].upper() and not changed_building:
                    anchor = latest_wing
        if not immediate and anchor is None:
            continue
        mention = _make(text, match.start(), match.end(), engineering,
                        wing=match["wing"].upper(), room=match["room"],
                        rule="contextual:previous_engineering_wing" if anchor else "contextual:engineering_room")
        if anchor is not None:
            mention["context_anchor"] = {key: anchor[key] for key in ("text", "start", "end", "wing")}
        mentions.append(mention)
    # Prefer the most informative span when an alias is contained in a room.
    mentions.sort(key=lambda m: (m["start"], -(m["end"] - m["start"])))
    result = []
    for mention in mentions:
        if not any(other["start"] <= mention["start"] and mention["end"] <= other["end"] for other in result):
            result.append(mention)
    return result


def _entity_spans(entity: dict | str, text: str) -> list[tuple[int, int]]:
    value = entity.get("text", "") if isinstance(entity, dict) else entity
    if not value:
        return []
    if isinstance(entity, dict):
        start, end = entity.get("start"), entity.get("end")
        if isinstance(start, int) and isinstance(end, int) and text[start:end].casefold() == value.casefold():
            return [(start, end)]
    return [(m.start(), m.end()) for m in re.finditer(re.escape(value), text, re.IGNORECASE)]


def entity_is_place(entity: dict | str, source_text: str = "", mentions: list[dict] | None = None) -> bool:
    """True only when every occurrence without explicit offsets is a place.

    A tag may be a subspan of a room mention. The reverse is allowed only for
    trailing Korean particles, so a feature containing a building name survives.
    """
    value = entity.get("text", "") if isinstance(entity, dict) else entity
    source_text = source_text or value
    spans = _entity_spans(entity, source_text)
    places = detect_places(source_text) if mentions is None else mentions
    if not spans:
        return False
    def covered(start: int, end: int) -> bool:
        for place in places:
            if place["role"] != "event":
                continue
            if place["start"] <= start and end <= place["end"]:
                return True
            if place["start"] <= start < place["end"] and end >= place["end"]:
                trailing = source_text[place["end"]:end].strip()
                if re.fullmatch(r"(?:에서|에서는|에|의|은|는|이|가|을|를|으로|로|과|와|쪽|앞|옆|뒤)*", trailing):
                    return True
        return False
    return all(covered(start, end) for start, end in spans)
