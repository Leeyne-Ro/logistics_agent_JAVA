package com.leeyne.logistics.config;

import com.leeyne.logistics.mapper.DispatchSimulationMapper;
import com.leeyne.logistics.service.DispatchSimulationService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.LongStream;

import static org.mockito.Mockito.*;

class DispatchSimulationWorkerTest {
    @Test
    void schedulingStartsByDefaultAndCanBeDisabled() {
        var mapper = mock(DispatchSimulationMapper.class);
        var service = mock(DispatchSimulationService.class);
        when(mapper.currentUtcTime()).thenReturn(LocalDateTime.of(2030, 1, 1, 0, 0));
        when(mapper.findDueBatchIds(any(), anyLong(), anyInt())).thenReturn(List.of());
        var runner = new ApplicationContextRunner()
                .withBean(DispatchSimulationMapper.class, () -> mapper)
                .withBean(DispatchSimulationService.class, () -> service)
                .withUserConfiguration(DispatchSimulationWorker.class);
        runner.run(context -> {
            org.junit.jupiter.api.Assertions.assertNotNull(context.getBean(DispatchSimulationWorker.class));
            verify(mapper, timeout(2000).atLeastOnce()).currentUtcTime();
        });
        clearInvocations(mapper, service);
        runner.withPropertyValues("app.simulation.enabled=false").run(context -> {
            org.junit.jupiter.api.Assertions.assertTrue(context.getBeansOfType(DispatchSimulationWorker.class).isEmpty());
            verifyNoInteractions(mapper, service);
        });
    }

    @Test
    void continuesAfterFailedBatchAndRetriesOnNextPoll() {
        var mapper = mock(DispatchSimulationMapper.class);
        var service = mock(DispatchSimulationService.class);
        var now = LocalDateTime.of(2030, 1, 1, 0, 0);
        when(mapper.currentUtcTime()).thenReturn(now);
        when(mapper.findDueBatchIds(now, 0, 100)).thenReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("test failure")).doNothing().when(service).advanceBatch(1, now);
        var worker = new DispatchSimulationWorker(mapper, service);
        worker.poll();
        worker.poll();
        verify(service, times(2)).advanceBatch(1, now);
        verify(service, times(2)).advanceBatch(2, now);
    }

    @Test
    void usesKeysetPagesSoFirstPageCannotStarveLaterBatches() {
        var mapper = mock(DispatchSimulationMapper.class);
        var service = mock(DispatchSimulationService.class);
        var now = LocalDateTime.of(2030, 1, 1, 0, 0);
        when(mapper.currentUtcTime()).thenReturn(now);
        when(mapper.findDueBatchIds(now, 0, 100)).thenReturn(LongStream.rangeClosed(1, 100).boxed().toList());
        when(mapper.findDueBatchIds(now, 100, 100)).thenReturn(List.of(101L));
        new DispatchSimulationWorker(mapper, service).poll();
        verify(service).advanceBatch(1, now);
        verify(service).advanceBatch(100, now);
        verify(service).advanceBatch(101, now);
        verify(mapper, times(1)).currentUtcTime();
        verify(mapper).findDueBatchIds(now, 100, 100);
    }
}
