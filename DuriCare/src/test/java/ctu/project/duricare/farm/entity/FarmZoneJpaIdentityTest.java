package ctu.project.duricare.farm.entity;

import java.sql.Connection;
import java.sql.ResultSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real PostgreSQL and Hibernate proxies only in a guarded, task-owned test database. */
@IsolatedDatabaseTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FarmZoneJpaIdentityTest {

    private final String schema = "test_arch_identity_" + UUID.randomUUID().toString().replace("-", "");
    private LocalContainerEntityManagerFactoryBean factory;
    private EntityManagerFactory entities;
    private EntityManager entityManager;
    private Statistics statistics;
    private Farm detachedFarm;
    private Zone detachedZone;

    @BeforeAll
    void startIsolatedModel() throws Exception {
        TestDatabaseGuard.validateConfigured();
        try (Connection connection = TestDatabaseGuard.connection(); var statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare.alerting.entity", "ctu.project.duricare.care.entity",
                "ctu.project.duricare.farm.entity", "ctu.project.duricare.telemetry.entity");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", schema,
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy", "hibernate.generate_statistics",
                "true", "hibernate.jpa.compliance.proxy", "true"));
        factory.afterPropertiesSet();
        entities = Objects.requireNonNull(factory.getObject());
        statistics = entities.unwrap(SessionFactory.class).getStatistics();
    }

    @BeforeEach
    void seedAndDetach() {
        entityManager = entities.createEntityManager();
        entityManager.getTransaction().begin();
        detachedFarm = Farm.builder().name("TEST identity farm").build();
        entityManager.persist(detachedFarm);
        detachedZone = Zone.builder().code("TEST-IDENTITY-" + UUID.randomUUID()).farm(detachedFarm).build();
        entityManager.persist(detachedZone);
        entityManager.getTransaction().commit();
        entityManager.clear();
        statistics.clear();
    }

    @AfterEach
    void closeEntityManager() {
        if (entityManager != null && entityManager.isOpen()) {
            if (entityManager.getTransaction().isActive()) {
                entityManager.getTransaction().rollback();
            }
            entityManager.close();
        }
    }

    @AfterAll
    void stopIsolatedModel() throws Exception {
        if (factory != null) {
            factory.destroy();
        }
        if (!schema.matches("test_arch_identity_[a-f0-9]{32}")) {
            throw new IllegalStateException("Unsafe test schema cleanup");
        }
        try (Connection connection = TestDatabaseGuard.connection(); var statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    @Test
    void generatedIdsKeepBothEntitiesInTheirOriginalHashCollections() {
        Farm farm = Farm.builder().name("TEST generated ID").build();
        Zone zone = Zone.builder().code("TEST-GENERATED-" + UUID.randomUUID()).farm(farm).build();
        Set<AbstractJpaEntity> members = new HashSet<>();
        members.add(farm);
        members.add(zone);
        int farmHash = farm.hashCode();
        int zoneHash = zone.hashCode();

        entityManager.getTransaction().begin();
        entityManager.persist(farm);
        entityManager.persist(zone);
        entityManager.flush();
        entityManager.getTransaction().commit();

        assertThat(farm.getId()).isNotNull();
        assertThat(zone.getId()).isNotNull();
        assertThat(farm.hashCode()).isEqualTo(farmHash);
        assertThat(zone.hashCode()).isEqualTo(zoneHash);
        assertThat(members.contains(farm)).isTrue();
        assertThat(members.contains(zone)).isTrue();
    }

    @Test
    void detachedFarmProxyObjectMethodsDoNotInitializeOrQuery() {
        Farm proxy = entityManager.getReference(Farm.class, detachedFarm.getId());
        assertThat(Hibernate.isInitialized(proxy)).isFalse();
        entityManager.close();
        statistics.clear();

        assertSameIdentityWithoutLoading(detachedFarm, proxy, "Farm");
    }

    @Test
    void detachedZoneProxyObjectMethodsDoNotInitializeItsEagerFarm() {
        Zone proxy = entityManager.getReference(Zone.class, detachedZone.getId());
        assertThat(Hibernate.isInitialized(proxy)).isFalse();
        entityManager.close();
        statistics.clear();

        assertSameIdentityWithoutLoading(detachedZone, proxy, "Zone");
    }

    @Test
    void equalityAcrossPersistenceContextsIsSymmetricWithoutLoadingTheProxy() {
        Farm proxy = entityManager.getReference(Farm.class, detachedFarm.getId());
        Farm separatelyLoaded;
        try (EntityManager otherContext = entities.createEntityManager()) {
            separatelyLoaded = otherContext.find(Farm.class, detachedFarm.getId());
        }
        entityManager.close();
        statistics.clear();

        assertSameIdentityWithoutLoading(separatelyLoaded, proxy, "Farm");
    }

    @Test
    void differentDetachedProxyIdsCanBeComparedWithoutLoadingEither() {
        entityManager.getTransaction().begin();
        Farm otherFarm = Farm.builder().name("TEST other identity").build();
        entityManager.persist(otherFarm);
        entityManager.getTransaction().commit();
        Long otherId = otherFarm.getId();
        entityManager.clear();
        Farm first = entityManager.getReference(Farm.class, detachedFarm.getId());
        Farm second = entityManager.getReference(Farm.class, otherId);
        entityManager.close();
        statistics.clear();

        assertThat(first.equals(second)).isFalse();
        assertThat(second.equals(first)).isFalse();
        assertThat(Hibernate.isInitialized(first)).isFalse();
        assertThat(Hibernate.isInitialized(second)).isFalse();
        assertThat(statistics.getPrepareStatementCount()).isZero();
    }

    @Test
    void differentProxyTypesWithTheSameNumericIdRemainUnequalWithoutLoading() {
        Long sameNumericId = detachedZone.getId();
        Farm farmProxy = entityManager.getReference(Farm.class, sameNumericId);
        Zone zoneProxy = entityManager.getReference(Zone.class, sameNumericId);
        entityManager.close();
        statistics.clear();

        assertThat(farmProxy.equals(zoneProxy)).isFalse();
        assertThat(zoneProxy.equals(farmProxy)).isFalse();
        assertThat(Hibernate.isInitialized(farmProxy)).isFalse();
        assertThat(Hibernate.isInitialized(zoneProxy)).isFalse();
        assertThat(statistics.getPrepareStatementCount()).isZero();
    }

    @Test
    void mergingADetachedFarmRetainsItsDatabaseIdentity() {
        detachedFarm.setName("TEST renamed detached farm");
        entityManager.getTransaction().begin();
        Farm managed = entityManager.merge(detachedFarm);
        entityManager.getTransaction().commit();

        assertThat(managed).isNotSameAs(detachedFarm);
        assertThat(managed.equals(detachedFarm)).isTrue();
        assertThat(detachedFarm.equals(managed)).isTrue();
        assertThat(entityManager.find(Farm.class, detachedFarm.getId()).getName())
                .isEqualTo("TEST renamed detached farm");
    }

    @Test
    void ormEntitiesAttributesAndPhysicalColumnsStayUnchanged() throws Exception {
        var metamodel = entities.getMetamodel();
        assertThat(metamodel.getEntities().stream().map(type -> type.getJavaType().getSimpleName()))
                .containsExactlyInAnyOrder("Farm", "Zone", "Tree", "Sensor", "SensorReading", "CareLog", "Alert");
        assertThatThrownBy(() -> metamodel.entity(AbstractJpaEntity.class))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(metamodel.entity(Farm.class).getAttributes().stream().map(attribute -> attribute.getName()))
                .containsExactlyInAnyOrder("id", "name", "location", "area", "zones", "latitude", "longitude");
        assertThat(metamodel.entity(Zone.class).getAttributes().stream().map(attribute -> attribute.getName()))
                .containsExactlyInAnyOrder("id", "code", "name", "area", "soilType", "farm", "trees", "sensors");
        assertThat(columns("farm")).containsExactlyInAnyOrder("id", "name", "location", "area", "latitude",
                "longitude");
        assertThat(columns("zone")).containsExactlyInAnyOrder("id", "code", "name", "area", "soil_type", "farm_id");
    }

    private void assertSameIdentityWithoutLoading(AbstractJpaEntity real, AbstractJpaEntity proxy, String type) {
        assertThat(real.equals(proxy)).isTrue();
        assertThat(proxy.equals(real)).isTrue();
        assertThat(proxy.hashCode()).isEqualTo(real.hashCode());
        assertThat(proxy.toString()).isEqualTo(type + "[id=" + real.getId() + "]");
        assertThat(Hibernate.isInitialized(proxy)).isFalse();
        assertThat(statistics.getPrepareStatementCount()).isZero();
    }

    private Set<String> columns(String table) throws Exception {
        try (Connection connection = TestDatabaseGuard.connection();
                var statement = connection.prepareStatement(
                        "SELECT column_name FROM information_schema.columns WHERE table_schema=? AND table_name=?")) {
            statement.setString(1, schema);
            statement.setString(2, table);
            try (ResultSet rows = statement.executeQuery()) {
                Set<String> columns = new TreeSet<>();
                while (rows.next()) {
                    columns.add(rows.getString(1));
                }
                return columns;
            }
        }
    }
}
