package com.studyhub.app.persistence;

import com.studyhub.domain.model.SysUser;
import com.studyhub.infra.mapper.SysUserMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UserProfilePersistenceTest {
    @Test
    void savesPublicFieldsAndListsConnectionsInBothDirections() throws Exception {
        String url = "jdbc:h2:mem:profile_contract;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        var dataSource = new DriverManagerDataSource(url, "sa", "");
        Flyway.configure().dataSource(dataSource).load().migrate();
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update("""
                INSERT INTO sys_user (id, username, email, display_name, password_hash, interests_json)
                VALUES (101, 'alice', 'alice@example.test', 'Alice', 'test', '[]'),
                       (102, 'bob', 'bob@example.test', 'Bob', 'test', '[]')
                """);
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (101, 3)");
        jdbc.update("INSERT INTO user_follow (follower_id, followee_id) VALUES (102, 101)");

        var bean = new SqlSessionFactoryBean();
        bean.setDataSource(dataSource);
        var configuration = new org.apache.ibatis.session.Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        bean.setConfiguration(configuration);
        bean.setMapperLocations(new ClassPathResource("mapper/SysUserMapper.xml"));
        SqlSessionFactory factory = bean.getObject();

        try (var session = factory.openSession(true)) {
            var mapper = session.getMapper(SysUserMapper.class);
            mapper.updateProfile(SysUser.builder().id(101L).displayName("New Alice").avatar("")
                    .title("Java").bio("Learning notes").interestsJson("[\"MySQL\"]").build());

            var profile = mapper.selectPublicProfile(101L);
            assertEquals("New Alice", profile.displayName());
            assertEquals("MEMBER", profile.role());
            assertEquals(1, profile.followerCount());
            assertEquals(0, profile.followingCount());
            assertEquals("alice@example.test", mapper.selectById(101L).getEmail());
            assertEquals(102L, mapper.selectPublicConnections(101L, true).get(0).id());
            assertEquals(101L, mapper.selectPublicConnections(102L, false).get(0).id());
        }
    }
}
