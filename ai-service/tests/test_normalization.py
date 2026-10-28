from types import SimpleNamespace

from app.normalization import clean_entity, normalize_tags, trim_particles


def token(surface, pos, start):
    return SimpleNamespace(surface=surface, feature=SimpleNamespace(pos=pos), span=SimpleNamespace(start=start))


class MecabFixture:
    """Fixed parses exercise normalization without a native Mecab dependency."""
    def parse(self, text):
        if text == "지갑을":
            return [token("지갑", "NNG", 0), token("을", "JKO", 2)]
        if text == "키링":
            return [token("키", "NNG", 0), token("링", "JKO", 1)]
        if text == "가죽이고":
            return [token("가죽", "NNG", 0), token("이", "VCP", 2), token("고", "EC", 3)]
        return [token(text, "NNG", 0)]


def test_particles_copula_and_keyring_guard():
    mecab = MecabFixture()
    assert trim_particles("지갑을", mecab) == "지갑"
    assert trim_particles("키링", mecab) == "키링"
    assert trim_particles("가죽이고", mecab) == "가죽"


def test_clean_tag_identity_order_dedup_and_nfkc():
    tags = normalize_tags([
        {"label": "color", "text": "검정색"}, {"label": "color", "text": "블랙"},
        {"label": "object", "text": "지갑을"}, {"label": "marking", "text": "ＡＢ Ｃ"},
    ], MecabFixture())
    assert tags == [{"attribute": "color", "value": "black"}, {"attribute": "marking", "value": "abc"},
                    {"attribute": "object", "value": "지갑"}]


def test_excludes_context_and_mislabelled_or_unknown_colors():
    for label, value, reason in [
        ("object", "지갑\n카드", "cross_line_span"), ("part", "앞", "standalone_direction"),
        ("object", "공학관", "campus_place_context"), ("part", "검은색", "color_under_noncolor_label"),
        ("color", "메탈릭", "unrecognized_color"), ("count", "2026년", "not_a_physical_count"),
    ]:
        assert clean_entity({"label": label, "text": value}, MecabFixture()) == (None, reason)
    assert clean_entity({"label": "count", "text": "두 개"}, MecabFixture()) == (("count", "두개"), None)


def entity_at(source, value, label="model", *, occurrence=0):
    start = -1
    for _ in range(occurrence + 1):
        start = source.index(value, start + 1)
    return {"label": label, "text": value, "start": start, "end": start + len(value), "confidence": 0.9}


class ParticleMecabFixture(MecabFixture):
    def parse(self, text):
        for suffix, pos in [("의", "JKB"), ("에서", "JKB"), ("는", "JX"), ("가", "JKS")]:
            if text.endswith(suffix) and len(text) > len(suffix):
                return [token(text[:-len(suffix)], "NNG", 0), token(suffix, pos, len(text) - len(suffix))]
        return super().parse(text)


def test_brand_particles_merge_without_mutating_raw_entities():
    from copy import deepcopy
    from app.normalization import normalize_tags_with_audit

    source = "로지텍 마우스입니다. 로지텍의 글자가 있고 로지텍에서는 같은 모델을 팝니다."
    entities = [entity_at(source, value, "brand") for value in ["로지텍", "로지텍의", "로지텍에서는"]]
    original = deepcopy(entities)
    audit = normalize_tags_with_audit(entities, ParticleMecabFixture(), source)
    assert audit["normalized_tags"] == [{"attribute": "brand", "value": "로지텍", "confidence": 0.9}]
    assert audit["merges"] == [{"attribute": "brand", "value": "로지텍", "entity_indexes": [0, 1, 2]}]
    assert entities == original


def test_pos_and_allowlist_are_both_required_for_particle_removal():
    # "의" is only stripped when the analyzer calls it a particle.
    assert trim_particles("로지텍의", MecabFixture()) == "로지텍의"
    assert trim_particles("로지텍의", ParticleMecabFixture()) == "로지텍"
    assert trim_particles("키링", ParticleMecabFixture()) == "키링"
    assert trim_particles("은", ParticleMecabFixture()) == "은"


def test_marking_keeps_literal_particles_but_removes_grammatical_particle():
    mecab = ParticleMecabFixture()
    for source, value in [
        ('케이스에 "서울에서"라고 적혀 있습니다.', "서울에서"),
        ('서울에서라고 적힌 스티커가 붙어 있습니다.', "서울에서"),
        ("‘로지텍의’라는 문구가 새겨진 지갑입니다.", "로지텍의"),
    ]:
        tag, reason = clean_entity(entity_at(source, value, "marking"), mecab, source)
        assert (tag, reason) == (("marking", value), None)
    source = "케이스에 NYC가 적혀 있습니다."
    assert clean_entity(entity_at(source, "NYC가", "marking"), mecab, source) == (("marking", "nyc"), None)


def test_unknown_source_preserves_literal_marking_suffix():
    assert clean_entity({"text": "서울에서", "label": "marking"}, ParticleMecabFixture()) == (("marking", "서울에서"), None)


def test_real_model_numbers_are_not_blanket_room_patterns():
    for model in ["G304", "A1510", "B612"]:
        source = f"제품 모델명은 {model}이고 검은색 마우스입니다."
        assert clean_entity(entity_at(source, model), MecabFixture(), source) == (("model", model.casefold()), None)
        assert clean_entity({"text": model, "label": "model"}, MecabFixture()) == (("model", model.casefold()), None)


def test_campus_rooms_are_excluded_in_event_context():
    from app.normalization import normalize_tags_with_audit

    for room in ["공C352", "신공1210", "종강102", "공A1510", "공A1210", "공A1321"]:
        source = f"{room}에서 로지텍 마우스를 잃어버렸습니다."
        audit = normalize_tags_with_audit([entity_at(source, room)], MecabFixture(), source)
        # The room never becomes a physical attribute; a resolved building+room may appear only as place_room (v4).
        assert [tag for tag in audit["normalized_tags"] if tag["attribute"] != "place_room"] == []
        assert audit["dropped"][0]["reason"] == "campus_place_context"


def test_printed_campus_names_and_room_codes_remain_physical_features():
    for source, text, label in [
        ("건국대 로고가 새겨진 지갑입니다.", "건국대", "marking"),
        ("신공1010이라고 적힌 스티커가 붙어 있습니다.", "신공1010", "marking"),
        ("공A1510이라는 문구가 있는 파란 케이스입니다.", "공A1510", "model"),
    ]:
        assert clean_entity(entity_at(source, text, label), MecabFixture(), source) == ((label, text.casefold()), None)


def test_repeated_room_mentions_use_model_offsets_to_preserve_printed_one():
    source = "신공1010에서 '신공1010'이라고 적힌 스티커가 있는 지갑을 잃어버렸습니다."
    event = entity_at(source, "신공1010", "model", occurrence=0)
    marking = entity_at(source, "신공1010", "marking", occurrence=1)
    assert clean_entity(event, MecabFixture(), source)[0] is None
    assert clean_entity(marking, MecabFixture(), source) == (("marking", "신공1010"), None)


def test_normalization_keeps_attribute_identity_and_tag_set_deterministic():
    entities = [
        {"label": "brand", "text": "로지텍의"}, {"label": "brand", "text": "로지텍"},
        {"label": "marking", "text": "로지텍"}, {"label": "color", "text": "파란색"},
    ]
    expected = [{"attribute": "brand", "value": "로지텍"}, {"attribute": "color", "value": "blue"},
                {"attribute": "marking", "value": "로지텍"}]
    assert normalize_tags(entities, ParticleMecabFixture()) == expected
    assert normalize_tags(list(reversed(entities)), ParticleMecabFixture()) == expected


def test_standalone_floor_requires_locative_context_not_printed_feature():
    for source, value in [("3층에서 마우스를 잃어버렸어요.", "3층"),
                          ("지하 1층 복도에서 지갑을 주웠어요.", "지하 1층"),
                          ("352호에서 마우스를 잃어버렸어요.", "352호")]:
        assert clean_entity(entity_at(source, value), MecabFixture(), source) == (None, "generic_location_context")
    for source, value in [("3층이라고 적힌 노트입니다.", "3층"),
                          ("352호라는 문구가 있는 파우치입니다.", "352호")]:
        assert clean_entity(entity_at(source, value), MecabFixture(), source) == (("model", value), None)


def test_place_room_tags_require_event_role_building_and_room():
    from app.campus_places import detect_places
    from app.normalization import place_room_tags
    both = detect_places("신공학관 1010호에서 검정 지갑을 잃어버렸어요.")
    assert place_room_tags(both) == [{"attribute": "place_room", "value": "신공학관:1010", "confidence": 1.0}]
    wing = detect_places("공A1510에서 마우스를 주웠습니다.")
    assert place_room_tags(wing) == [{"attribute": "place_room", "value": "공학관:A1510", "confidence": 1.0}]
    building_only = detect_places("공학관에서 마우스를 주웠습니다.")
    assert place_room_tags(building_only) == []
    printed = detect_places("'신공1010'이라고 적힌 스티커가 있는 지갑입니다.")
    assert place_room_tags(printed) == []
    assert place_room_tags(None) == []


def test_normalized_tags_append_place_room_after_attribute_tags():
    source = "신공학관 1010호에서 검정 지갑을 잃어버렸어요."
    entities = [entity_at(source, "검정", "color"), entity_at(source, "지갑", "object")]
    tags = normalize_tags(entities, MecabFixture(), source_text=source)
    assert tags == [{"attribute": "color", "value": "black", "confidence": 0.9},
                    {"attribute": "object", "value": "지갑", "confidence": 0.9},
                    {"attribute": "place_room", "value": "신공학관:1010", "confidence": 1.0}]


def test_tag_confidence_is_max_of_merged_entities_and_absent_without_source_confidence():
    source = "로지텍 로지텍의 파란색 마우스"
    strong = entity_at(source, "로지텍", "brand", occurrence=0); strong["confidence"] = 0.95
    weak = entity_at(source, "로지텍의", "brand"); weak["confidence"] = 0.55
    tags = normalize_tags([strong, weak], ParticleMecabFixture(), source_text=source)
    assert tags == [{"attribute": "brand", "value": "로지텍", "confidence": 0.95}]
    bare = [{"label": "color", "text": "파란색"}]
    assert normalize_tags(bare, ParticleMecabFixture()) == [{"attribute": "color", "value": "blue"}]
