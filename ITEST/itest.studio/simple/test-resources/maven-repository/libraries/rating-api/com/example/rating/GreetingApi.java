package com.example.rating;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

/** The part of the service API that a library of the company declares. */
public interface GreetingApi {

    @GET
    @Path("/greeting/{name}")
    Object hello(@PathParam("name") String name);
}
