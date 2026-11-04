package ctu.project.DuriCare.testing;

import java.lang.annotation.*;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.ContextConfiguration;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@ExtendWith(TestDatabaseGuard.class)
@ContextConfiguration(initializers = TestDatabaseGuard.class)
public @interface IsolatedDatabaseTest {
}
