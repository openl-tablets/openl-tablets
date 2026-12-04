package org.openl.rules.repository.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import lombok.Setter;

import org.openl.util.StringUtils;

@Setter
public class JdbcDBRepository extends DBRepository {
    private String uri;
    private String login;
    private String password;

    @Override
    protected Connection createConnection() throws SQLException {
        if (StringUtils.isBlank(login)) {
            return DriverManager.getConnection(uri);
        } else {
            return DriverManager.getConnection(uri, login, password);
        }
    }
}
