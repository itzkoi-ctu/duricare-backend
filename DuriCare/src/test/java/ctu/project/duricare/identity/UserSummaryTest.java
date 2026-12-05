package ctu.project.duricare.identity;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.identity.dto.UserSummary;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;

import static org.assertj.core.api.Assertions.assertThat;

class UserSummaryTest {
    @ParameterizedTest
    @EnumSource(Role.class)
    void ID01_persistedAccountIdAndExistingFieldsAreMappedForEveryRole(Role role) {
        var user = new User();
        user.setId(1042L);
        user.setEmail("test-identity@example.invalid");
        user.setRole(role);
        if (role == Role.OWNER) {
            var farm = new Farm();
            farm.setId(207L);
            user.setFarm(farm);
        }
        var summary = UserSummary.from(user);
        assertThat(summary.id()).isEqualTo(user.getId());
        assertThat(summary.email()).isEqualTo(user.getEmail());
        assertThat(summary.role()).isEqualTo(role);
        assertThat(summary.farmId()).isEqualTo(role == Role.OWNER ? 207L : null);
        var node = JsonMapper.builder().build().valueToTree(summary);
        assertThat(node.propertyNames()).containsExactlyInAnyOrder("id", "email", "role", "farmId");
        assertThat(node.path("id").isIntegralNumber()).isTrue();
        assertThat(node.path("id").asLong()).isEqualTo(1042L);
        assertThat(node.path("farmId").isNull()).isEqualTo(role != Role.OWNER);
    }
}
