package org.openl.rules.project.validation.openapi.test;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

/**
 * A path parameter that is not the first parameter of its method.
 *
 * @author Yury Molchan
 */
public interface PathParameterPositionTemplate {

    @GET
    @Path("/mySpr/{b}")
    Double mySpr(@QueryParam("a") int a, @PathParam("b") float b);
}
