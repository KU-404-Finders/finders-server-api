package com.finders.app.match;

import com.finders.domain.match.service.ItemMatchJobRunner;
import com.finders.domain.match.service.MatchJobExecutor;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * MatchJobExecutor 인터페이스 구현체.
 *
 * submitFoundItemMatch()를 호출하면:
 * - 호출한 쪽(이벤트 리스너)은 바로 리턴
 * - match-job- 스레드가 나중에 itemMatchJobRunner.runFoundItemMatch() 실행
 *
 * @Async 때문에 이 클래스의 메서드는 프록시를 통해 다른 스레드에서 실행됩니다.
 */
@Component
@RequiredArgsConstructor
public class AsyncMatchJobExecutor implements MatchJobExecutor {

    private final ItemMatchJobRunner itemMatchJobRunner;

    @Override
    @Async("matchJobExecutor")
    public void submitFoundItemMatch(Long foundItemId) {
        itemMatchJobRunner.runFoundItemMatch(foundItemId);
    }

    @Override
    @Async("matchJobExecutor")
    public void submitLostItemMatch(Long lostItemId) {
        itemMatchJobRunner.runLostItemMatch(lostItemId);
    }
}
