package ctu.project.DuriCare.device.iotlab;

import java.time.*;
import java.util.*;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import ctu.project.DuriCare.notification.NotificationSender;

import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static ctu.project.DuriCare.device.iotlab.IotLabTestSupport.*;

class IotLabHealthServiceTest {
    final IotLabProperties props = properties("http://TEST.invalid");
    final IotLabStreamMappingRepository mappings = mock(IotLabStreamMappingRepository.class);
    final IotLabMappingProgressRepository progress = mock(IotLabMappingProgressRepository.class);
    final IotLabHealthNotificationRepository records = mock(IotLabHealthNotificationRepository.class);
    final NotificationSender sender = mock(NotificationSender.class);
    final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    final Map<Long, IotLabHealthNotificationState> persisted = new HashMap<>();
    final IotLabStreamMapping mapping = mapping(104);

    IotLabHealthService service() {
        return new IotLabHealthService(props, mappings, progress, records, sender, tx, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    IotLabHealthServiceTest() {
        props.setHealthNotify(true);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(mappings.findByEnabledTrueOrderByStreamIdAsc()).thenReturn(List.of(mapping));
        when(records.findForUpdate(anyLong())).thenAnswer(i -> Optional.ofNullable(persisted.get(i.getArgument(0))));
        when(records.saveAndFlush(any())).thenAnswer(i -> {
            IotLabHealthNotificationState s = i.getArgument(0);
            persisted.put(s.getMappingId(), s);
            return s;
        });
    }

    @Test
    void healthMessageSentOnceNoRepeatAfterRestartAndRecoverySentOnce() {
        mapping.setLastResultTime(NOW.minus(Duration.ofHours(3)));
        service().check();
        service().check();
        verify(sender, times(1)).send(contains("state=STALE"));
        mapping.setLastResultTime(NOW.minusSeconds(30));
        service().check();
        service().check();
        verify(sender, times(1)).send(contains("RECOVERED"));
        verify(sender, times(2)).send(anyString());
        assertThat(persisted.get(mapping.getId()).isNotified()).isFalse();
    }

    @Test
    void flagOffSendsNothingAndDoesNotClaimTransition() {
        props.setHealthNotify(false);
        service().check();
        verifyNoInteractions(sender, records, mappings, progress);
    }

    @Test
    void blockedMappingNotifiesEvenWhenFresh() {
        mapping.setLastResultTime(NOW);
        var state = IotLabMappingProgress.fresh(mapping.getId());
        state.setBlockedSince(NOW);
        when(progress.findAllById(any())).thenReturn(List.of(state));
        service().check();
        service().check();
        verify(sender, times(1)).send(contains("state=BLOCKED"));
    }
}
