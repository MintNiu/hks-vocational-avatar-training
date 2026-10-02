package com.xihack.vocational.application.service;

import com.xihack.vocational.common.BusinessException;
import com.xihack.vocational.domain.model.SessionStatus;
import com.xihack.vocational.domain.model.TrainingSessionSummary;
import com.xihack.vocational.domain.repository.TrainingSessionRepository;
import com.xihack.vocational.domain.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 学习档案应用服务测试，覆盖用户校验和历史数据编排。
 */
class TrainingHistoryApplicationServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final TrainingSessionRepository sessionRepository = mock(TrainingSessionRepository.class);
    private final TrainingHistoryApplicationService service =
            new TrainingHistoryApplicationService(userRepository, sessionRepository);

    @Test
    void shouldReturnHistoryForExistingUser() {
        TrainingSessionSummary summary = new TrainingSessionSummary(
                11L,
                "销售需求挖掘",
                "零售导购",
                SessionStatus.COMPLETED,
                LocalDateTime.of(2026, 10, 2, 12, 56),
                LocalDateTime.of(2026, 10, 2, 12, 57),
                BigDecimal.valueOf(73.75),
                LocalDateTime.of(2026, 10, 2, 12, 57)
        );
        when(userRepository.existsById(1L)).thenReturn(true);
        when(sessionRepository.findByUserId(1L)).thenReturn(List.of(summary));

        List<TrainingSessionSummary> history = service.list(1L);

        assertThat(history).containsExactly(summary);
    }

    @Test
    void shouldRejectUnknownUser() {
        when(userRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> service.list(99L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("学员不存在");
    }
}
