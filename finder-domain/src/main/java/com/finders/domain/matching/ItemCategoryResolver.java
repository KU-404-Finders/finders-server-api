package com.finders.domain.matching;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Maps the free-text {@code kind} of a post to one of the app's categories.
 * Posts predate the fixed category list, so aliases such as "마우스" or "텀블러" are resolved;
 * "기타" and unknown kinds yield empty so they neither reward nor penalize a match.
 */
public final class ItemCategoryResolver {
    private ItemCategoryResolver() { }

    private record Category(String name, List<String> aliases) { }

    private static final List<Category> CATEGORIES = List.of(
            new Category("전자기기", List.of("전자기기", "전자", "이어폰", "헤드폰", "에어팟", "버즈", "마우스", "키보드", "노트북",
                    "휴대폰", "핸드폰", "스마트폰", "아이폰", "갤럭시", "충전", "태블릿", "아이패드", "보조배터리", "워치", "카메라")),
            new Category("지갑/카드", List.of("지갑", "카드", "학생증", "신분증", "교통카드", "체크카드")),
            new Category("의류/패션잡화", List.of("의류", "패션", "잡화", "옷", "모자", "장갑", "목도리", "신발", "안경", "시계", "액세서리", "악세사리")),
            new Category("가방/파우치", List.of("가방", "파우치", "에코백", "백팩", "크로스백")),
            new Category("책/문구/서류", List.of("책", "도서", "문구", "서류", "필통", "노트", "펜", "교재", "전공책")),
            new Category("텀블러/컵", List.of("텀블러", "컵", "물병", "보틀")),
            new Category("우산", List.of("우산", "양산")),
            new Category("열쇠/키링", List.of("열쇠", "키링", "키홀더", "차키")));

    public static Optional<String> canonical(String kind) {
        if (kind == null) return Optional.empty();
        String needle = kind.strip().toLowerCase(Locale.ROOT);
        if (needle.isEmpty() || needle.equals("기타")) return Optional.empty();
        for (Category category : CATEGORIES) {
            if (needle.equals(category.name().toLowerCase(Locale.ROOT))) return Optional.of(category.name());
        }
        for (Category category : CATEGORIES) {
            for (String alias : category.aliases()) {
                if (needle.contains(alias.toLowerCase(Locale.ROOT))) return Optional.of(category.name());
            }
        }
        return Optional.empty();
    }
}
