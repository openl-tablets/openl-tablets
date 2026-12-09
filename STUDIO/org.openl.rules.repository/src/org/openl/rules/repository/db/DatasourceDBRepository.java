package org.openl.rules.repository.db;

import java.sql.Connection;
import java.sql.SQLException;
import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.sql.DataSource;

import lombok.Setter;

import org.openl.util.StringUtils;

@Setter
public class DatasourceDBRepository extends DBRepository {

    private DataSource dataSource;
    private String uri;
    private String login;
    private String password;

    @Override
    protected Connection createConnection() throws SQLException {
        if (StringUtils.isBlank(login)) {
            return dataSource.getConnection();
        }
        return dataSource.getConnection(login, password);
    }

    @Override
    public void initialize() {
        init();
        super.initialize();
    }

    private void init() {
        if (dataSource != null) {
            return;
        }
        if (StringUtils.isBlank(uri)) {
            throw new IllegalStateException("Required 'uri' property is not defined.");
        }
        var initialContext = createInitialContext();
        try {
            dataSource = (DataSource) initialContext.lookup(uri);
        } catch (Exception e) {
            var exception = new IllegalStateException("Cannot determine JNDI [ %s ] name".formatted(uri), e);
            try {
                initialContext.close();
            } catch (Exception closing) {
                exception.addSuppressed(new IllegalStateException("Cannot close JNDI context", closing));
            }
            throw exception;
        }
        closeInitialContext(initialContext);
        if (dataSource == null) {
            throw new IllegalStateException("DataSource is not found in JNDI context by 'uri' : " + uri);
        }
    }

    private static InitialContext createInitialContext() {
        try {
            return new InitialContext();
        } catch (NamingException e) {
            throw new IllegalStateException("Cannot initialize JNDI context", e);
        }
    }

    private static void closeInitialContext(InitialContext initialContext) {
        try {
            initialContext.close();
        } catch (Exception e) {
            throw new IllegalStateException("Cannot close JNDI context", e);
        }
    }
}
