package org.openl.info;

import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.naming.NoInitialContextException;

final class JndiLogger extends OpenLLogger {

    @Override
    protected String getName() {
        return "jndi";
    }

    @Override
    protected void discover() throws NamingException {
        log("JNDI Context:");
        try {
            var ctx = new InitialContext();
            try {
                toMap(ctx, ctx.getNameInNamespace());
            } finally {
                ctx.close();
            }
        } catch (NoInitialContextException ex) {
            log("  ##### No initial JNDI context found.");
        }
    }

    private void toMap(Context ctx, String path) throws NamingException {
        var list = ctx.list(path);
        if (!list.hasMoreElements()) {
            log("  {} = [Empty] {}", path, ctx.lookup(path));
            return;
        }
        while (list.hasMoreElements()) {
            var next = list.next();
            var name = next.getName();
            var jndiPath = path + name;
            try {
                var value = ctx.lookup(jndiPath);
                if (value instanceof Context) {
                    toMap(ctx, jndiPath + "/");
                } else {
                    log("  {} = {}", jndiPath, value);
                }
            } catch (Exception t) {
                log("  {} ! {}", jndiPath, t.toString());
            }
        }
    }
}
