package ctu.project.duricare.farm.entity;

import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.util.AbstractList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class FarmZoneIdentityTest {

    enum EntityKind {
        FARM {
            @Override
            AbstractJpaEntity create() {
                return new Farm();
            }

            @Override
            void assignId(AbstractJpaEntity entity, Long id) {
                ((Farm) entity).setId(id);
            }

            @Override
            void changeName(AbstractJpaEntity entity) {
                ((Farm) entity).setName("TEST changed farm");
            }
        },
        ZONE {
            @Override
            AbstractJpaEntity create() {
                return new Zone();
            }

            @Override
            void assignId(AbstractJpaEntity entity, Long id) {
                ((Zone) entity).setId(id);
            }

            @Override
            void changeName(AbstractJpaEntity entity) {
                ((Zone) entity).setName("TEST changed zone");
            }
        };

        abstract AbstractJpaEntity create();
        abstract void assignId(AbstractJpaEntity entity, Long id);
        abstract void changeName(AbstractJpaEntity entity);
    }

    @ParameterizedTest
    @EnumSource(EntityKind.class)
    void distinctTransientInstancesRemainUnequal(EntityKind kind) {
        AbstractJpaEntity first = kind.create();
        AbstractJpaEntity second = kind.create();

        assertThat(first.equals(first)).isTrue();
        assertThat(first.equals(second)).isFalse();
        assertThat(second.equals(first)).isFalse();
        assertThat(new HashSet<>(List.of(first, second))).hasSize(2);
    }

    @ParameterizedTest
    @EnumSource(EntityKind.class)
    void samePersistedIdentityIsSymmetricAndTransitive(EntityKind kind) {
        AbstractJpaEntity first = kind.create();
        AbstractJpaEntity second = kind.create();
        AbstractJpaEntity third = kind.create();
        for (AbstractJpaEntity entity : List.of(first, second, third)) {
            kind.assignId(entity, 41L);
        }
        kind.changeName(second);

        assertThat(first.equals(second)).isTrue();
        assertThat(second.equals(first)).isTrue();
        assertThat(second.equals(third)).isTrue();
        assertThat(first.equals(third)).isTrue();
        assertThat(first.hashCode()).isEqualTo(second.hashCode());
        assertThat(new HashSet<>(List.of(first, second, third))).hasSize(1);
    }

    @ParameterizedTest
    @EnumSource(EntityKind.class)
    void differentIdsAndMissingIdsDoNotCompareEqual(EntityKind kind) {
        AbstractJpaEntity first = kind.create();
        AbstractJpaEntity second = kind.create();
        kind.assignId(first, 41L);
        assertThat(first.equals(second)).isFalse();
        assertThat(second.equals(first)).isFalse();
        kind.assignId(second, 42L);
        assertThat(first.equals(second)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(EntityKind.class)
    void hashCollectionMembershipSurvivesIdAssignment(EntityKind kind) {
        AbstractJpaEntity entity = kind.create();
        Set<AbstractJpaEntity> entities = new HashSet<>();
        entities.add(entity);
        int transientHash = entity.hashCode();

        kind.assignId(entity, 41L);
        kind.changeName(entity);

        assertThat(entity.hashCode()).isEqualTo(transientHash);
        assertThat(entities.contains(entity)).isTrue();
        assertThat(entities.remove(entity)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(EntityKind.class)
    void nullAndUnrelatedObjectsRemainUnequal(EntityKind kind) {
        AbstractJpaEntity entity = kind.create();
        kind.assignId(entity, 41L);

        assertThat(entity.equals(null)).isFalse();
        assertThat(entity.equals("TEST unrelated")).isFalse();
    }

    @ParameterizedTest
    @EnumSource(EntityKind.class)
    void diagnosticStringContainsOnlyTypeAndIdentity(EntityKind kind) {
        AbstractJpaEntity entity = kind.create();
        kind.changeName(entity);
        String name = entity.getClass().getSimpleName();

        assertThat(entity.toString()).isEqualTo(name + "[id=null]");
        kind.assignId(entity, 41L);
        assertThat(entity.toString()).isEqualTo(name + "[id=41]").doesNotContain("TEST changed");
    }

    @Test
    void equalNumericIdsDoNotMakeDifferentEntityTypesEqual() {
        Farm farm = Farm.builder().id(41L).build();
        Zone zone = Zone.builder().id(41L).build();

        assertThat(farm.equals(zone)).isFalse();
        assertThat(zone.equals(farm)).isFalse();
    }

    @Test
    void bidirectionalGraphDoesNotRecurseThroughObjectMethods() {
        Farm first = cyclicGraph();
        Farm second = cyclicGraph();

        assertThatCode(() -> {
            first.toString();
            first.hashCode();
            first.getZones().get(0).toString();
            first.getZones().get(0).hashCode();
        }).doesNotThrowAnyException();
        assertThat(first.equals(second)).isTrue();
        assertThat(first.getZones().get(0).equals(second.getZones().get(0))).isTrue();
    }

    @Test
    void lazyCollectionNeedNotBeTraversedForDiagnosticsOrIdentity() {
        Farm farm = Farm.builder().id(41L).build();
        farm.setZones(new AbstractList<>() {
            @Override
            public Zone get(int index) {
                throw new AssertionError("Relations must not be read");
            }

            @Override
            public int size() {
                throw new AssertionError("Relations must not be read");
            }
        });

        assertThat(farm.toString()).isEqualTo("Farm[id=41]");
        assertThat(farm.equals(Farm.builder().id(41L).build())).isTrue();
        assertThatCode(farm::hashCode).doesNotThrowAnyException();
    }

    @Test
    void existingConstructorsAndBuildersRemainAvailable() {
        Farm farm = new Farm(41L, "TEST farm", "TEST location", 2.0, List.of(), 10.0, 105.0);
        Zone zone = new Zone(42L, "TEST-zone", "TEST zone", 1.0, "TEST soil", farm, List.of(), List.of());

        assertThat(Farm.builder().id(farm.getId()).name(farm.getName()).build()).isEqualTo(farm);
        assertThat(Zone.builder().id(zone.getId()).code(zone.getCode()).build()).isEqualTo(zone);
        assertThat(new Farm().getId()).isNull();
        assertThat(new Zone().getId()).isNull();
    }

    @Test
    void farmJavaBeanPropertiesStayCompatible() throws Exception {
        assertThat(properties(Farm.class)).containsExactlyInAnyOrder("id", "name", "location", "area", "zones",
                "latitude", "longitude");
    }

    @Test
    void zoneJavaBeanPropertiesStayCompatible() throws Exception {
        assertThat(properties(Zone.class)).containsExactlyInAnyOrder("id", "code", "name", "area", "soilType", "farm",
                "trees", "sensors");
    }

    private static Set<String> properties(Class<?> entityClass) throws Exception {
        return Arrays.stream(Introspector.getBeanInfo(entityClass, Object.class).getPropertyDescriptors())
                .map(PropertyDescriptor::getName).collect(Collectors.toSet());
    }

    private static Farm cyclicGraph() {
        Farm farm = Farm.builder().id(41L).name("TEST cyclic farm").build();
        Zone zone = Zone.builder().id(42L).code("TEST cyclic zone").farm(farm).build();
        farm.setZones(List.of(zone));
        return farm;
    }
}
