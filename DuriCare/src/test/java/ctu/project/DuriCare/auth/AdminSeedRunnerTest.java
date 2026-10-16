package ctu.project.DuriCare.auth;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminSeedRunnerTest {
    @Test
    void seedBeanIsAbsentByDefaultAndPresentOnlyWhenExplicitlyEnabled() {
        var context = new ApplicationContextRunner().withUserConfiguration(AdminSeedRunner.class)
                .withBean(UserRepository.class, () -> mock(UserRepository.class))
                .withBean(org.springframework.security.crypto.password.PasswordEncoder.class, BCryptPasswordEncoder::new);
        context.run(application -> assertThat(application).doesNotHaveBean(AdminSeedRunner.class));
        context.withPropertyValues("admin.seed-enabled=true", "admin.seed-email=admin@test.invalid", "admin.seed-password=test-password")
                .run(application -> assertThat(application).hasSingleBean(AdminSeedRunner.class));
    }

    @Test
    void createsEncodedAdminAndDoesNotOverwriteExistingUser() {
        var users = mock(UserRepository.class);
        var encoder = new BCryptPasswordEncoder();
        when(users.findByEmail("admin@test.invalid")).thenReturn(Optional.empty(), Optional.of(new User()));
        var runner = new AdminSeedRunner(users, encoder, " Admin@Test.Invalid ", "test-password");
        runner.run();
        runner.run();
        var captured = ArgumentCaptor.forClass(User.class);
        verify(users, times(1)).saveAndFlush(captured.capture());
        User user = captured.getValue();
        assertThat(user.getRole()).isEqualTo(Role.ADMIN);
        assertThat(user.getFarmId()).isNull();
        assertThat(user.isEnabled()).isTrue();
        assertThat(encoder.matches("test-password", user.getPasswordHash())).isTrue();
    }

    @Test
    void missingSeedCredentialsFailClosed() {
        var runner = new AdminSeedRunner(mock(UserRepository.class), new BCryptPasswordEncoder(), "", "");
        assertThatThrownBy(runner::run).isInstanceOf(IllegalStateException.class);
    }
}
