package com.qingyun.systemconfig;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.qingyun.systemconfig.repository.SystemConfigRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class SystemConfigRepositoryTests {

    @Test
    void shouldRejectEmptyRetainedKeysInsteadOfDeletingAllConfigs() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        SystemConfigRepository repository = new SystemConfigRepository(jdbcTemplate);

        assertThrows(IllegalArgumentException.class, () -> repository.deleteByConfigKeyNotIn(List.of()));
        assertThrows(IllegalArgumentException.class, () -> repository.deleteByConfigKeyNotIn(null));
        verifyNoInteractions(jdbcTemplate);
    }
}
