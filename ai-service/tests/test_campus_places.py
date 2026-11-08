import json
from pathlib import Path

import pytest

from app.campus_places import DICTIONARY, detect_places, entity_is_place


@pytest.mark.parametrize("text,building,wing,room,floor", [
    ("공C352에서 잃어버렸어요", "공학관", "C", "352", 3),
    ("신공1210에서 분실", "신공학관", None, "1210", 12),
    ("종강102에서 습득", "법학관", None, "102", 1),
    ("공A1510에서 마우스 분실", "공학관", "A", "1510", 5),
    ("공A1210에서", "공학관", "A", "1210", 2),
    ("공A1321에서", "공학관", "A", "1321", 3),
    ("공과대 a1510에서 로지텍 마우스", "공학관", "A", "1510", 5),
    ("공학관 C동 3층 352호에서", "공학관", "C", "352", 3),
    ("종합강의동 203호 앞", "법학관", None, "203", 2),
    ("산학 217에서 분실", "산학협동관", None, "217", 2),
    ("B368 강의실에서", "공학관", "B", "368", 3),
])
def test_confirmed_room_examples(text, building, wing, room, floor):
    mention, = detect_places(text)
    assert (mention["canonical_building"], mention["wing"], mention["room"], mention["floor"]) == (building, wing, room, floor)
    assert mention["role"] == "event"
    assert text[mention["start"]:mention["end"]] == mention["text"]
    assert entity_is_place(mention["text"], text)


def test_dictionary_matches_all_current_canonical_buildings():
    # The source file is deliberately not required in the shipped Python image.
    source = Path(__file__).resolve().parents[2] / "finder-domain/src/main/resources/campus/konkuk_buildings_full_coordinates.json"
    expected = json.loads(source.read_text())["buildings"]
    assert len(DICTIONARY["buildings"]) == len(expected) == 36
    assert {b["name"] for b in expected} == {b["name"] for b in DICTIONARY["buildings"]}
    for building in expected:
        mention, = detect_places(building["name"] + "에서 찾았어요")
        assert mention["canonical_building"] == building["name"]


@pytest.mark.parametrize("text", [
    "신공1010이라고 적힌 스티커", "'신공1010'이 적혀 있는 투명 케이스",
    "신공학관 로고가 있는 가방", "각인: 종강102", "문구는 아닌 모델명 공A1510 마우스",
    "모델은 신공1010입니다", "공A1510 모델 마우스", "로지텍 G304 마우스", "애플 A1510 제품",
    "건국대 로고", "NYC 로고", "공학관을 그린 스티커", "종강102 글자가 새겨진 케이스",
])
def test_markings_and_real_models_survive(text):
    for mention in detect_places(text):
        assert not entity_is_place(mention["text"], text)
    assert not entity_is_place("G304", "로지텍 G304 마우스")
    assert not entity_is_place("A1510", "애플 A1510 제품")


def test_offsets_distinguish_same_spelling_in_different_roles():
    text = "공C352에서 공C352가 적힌 스티커가 있는 에어팟을 잃었습니다."
    mentions = detect_places(text)
    assert [m["role"] for m in mentions] == ["event", "marking"]
    for mention, expected in zip(mentions, [True, False]):
        assert entity_is_place({"text": mention["text"], "start": mention["start"], "end": mention["end"]}, text, mentions) is expected
    assert not entity_is_place("공C352", text, mentions)
    assert entity_is_place("공C352에서", text, mentions)


def test_unrelated_later_logo_does_not_hide_event_location():
    text = "신공1010에서 NYC 로고가 적힌 에어팟을 잃었습니다."
    assert entity_is_place("신공1010", text)
    assert not entity_is_place("NYC", text)


@pytest.mark.parametrize("alias", ["상허", "도서관", "기숙사", "쿨하우스", "새관", "상허기념관", "학관"])
def test_ambiguous_alias_keeps_candidates_without_inventing_building(alias):
    text = alias + "에서 잃어버렸어요"
    mention, = detect_places(text)
    assert mention["canonical_building"] is None
    assert mention["candidate_buildings"]
    assert mention["needs_review"]
    assert mention["role"] == "event"
    assert entity_is_place(alias, text)


def test_unknown_floor_is_not_invented_or_rejected():
    mention, = detect_places("공학a관 402호에 있던 카드")
    assert mention["room"] == "402"
    assert mention["floor"] is None
    assert mention["floor_validation"] == "unsupported_engineering_a_room"
    assert mention["needs_review"]
    assert entity_is_place("공학a관 402호", "공학a관 402호에 있던 카드")


def test_floor_bounds_are_advisory_not_permission_to_reject_or_clamp():
    mention, = detect_places("공C999에서")
    assert mention["floor"] == 9
    assert mention["floor_validation"] == "outside_recorded_range"
    assert entity_is_place("공C999", "공C999에서")
    mention, = detect_places("행정관 4층에서")
    assert mention["floor"] == 4
    assert mention["floor_validation"] == "reference_may_be_defaulted"
    mention, = detect_places("공학관 지하1층에서")
    assert mention["floor"] == -1
    assert mention["floor_validation"] == "basement_not_confirmed_by_reference"
    mention, = detect_places("학생회관 지하1층에서")
    assert mention["floor"] == -1
    assert mention["floor_validation"] == "within_recorded_range"


def test_explicit_floor_wins_but_conflict_is_flagged():
    mention, = detect_places("신공학관 3층 1210호")
    assert mention["floor"] == 3
    assert mention["room"] == "1210"
    assert mention["floor_validation"] == "explicit_floor_conflicts_with_room"


def test_affiliation_is_not_an_event_place():
    text = "기숙사 관생증을 분실했습니다"
    assert detect_places(text)[0]["role"] == "affiliation"
    assert not entity_is_place("기숙사", text)


def test_substrings_and_room_without_campus_context_are_not_places():
    assert not detect_places("마우스 모델 B368과 A1510")
    assert not detect_places("산학협동관광상품")
    assert not entity_is_place("공학관 로고", "공학관 로고가 새겨진 가방")
    assert not entity_is_place("공학관 지갑", "공학관 지갑")


def test_standalone_canonical_and_structured_codes_remain_compatible():
    assert entity_is_place({"text": "공학관", "label": "object"})
    assert entity_is_place({"text": "신공1010에서", "label": "brand"})
    assert not entity_is_place("G304")
    assert not entity_is_place("A1510")


def test_room_subspan_with_particle_is_still_a_place():
    text = "마우스 분실\n3/31 이후에 공과대 a1510에서 로지텍 무선 마우스"
    assert entity_is_place({"label": "model", "text": "a1510에서", "start": 20, "end": 27}, text)
    assert entity_is_place("a1510에서", text)
    assert not entity_is_place("a1510에서 로지텍", text)


@pytest.mark.parametrize("text,code,wing,floor", [
    ("공학관 C동 3층에서 가방을 주웠습니다. C352 앞 선반에 맡겼어요.", "C352", "C", 3),
    ("공학관 B동 4층에서 회색 고양이 키링 주웠어요. B460 앞 분실물 선반에 올려놨습니다.", "B460", "B", 4),
    ("공대 A동에서 수업을 들었어요. A1510에서 마우스를 놓쳤습니다.", "A1510", "A", 5),
])
def test_later_room_reference_requires_matching_explicit_wing(text, code, wing, floor):
    mention, = [m for m in detect_places(text) if m["text"] == code]
    assert mention["wing"] == wing
    assert mention["floor"] == floor
    assert mention["context_anchor"]["wing"] == wing
    assert "contextual:previous_engineering_wing" in mention["provenance"]
    assert entity_is_place(code, text)


@pytest.mark.parametrize("text,code", [
    ("공학관 B동에서 B460 마더보드를 잃어버렸어요.", "B460"),
    ("공학관 B동에서 모델명 B460 앞에 작은 흠집이 있는 물건을 잃어버렸어요.", "B460"),
    ("공학관 B동에서 B460에 호환되는 메인보드를 잃어버렸어요.", "B460"),
    ("공학관 B동에서 B460 앞면에 흠집이 있는 물건을 잃어버렸어요.", "B460"),
    ("공학관 C동에서 가방을 주웠어요. C352라고 적힌 스티커가 붙어있습니다.", "C352"),
    ("공학관 C동에서 가방을 주웠어요. B460 앞 선반에 맡겼어요.", "B460"),
    ("공학관 C동에서 나와 법학관으로 갔어요. C352 앞 선반에 맡겼어요.", "C352"),
    ("공학관에서 가방을 주웠어요. C352 앞 선반에 맡겼어요.", "C352"),
    ("공학관 B동에서 B460M 모델을 잃어버렸어요.", "B460M"),
])
def test_campus_mention_alone_does_not_turn_product_or_unresolved_code_into_room(text, code):
    assert not entity_is_place(code, text)
