package sms.web;

import io.javalin.security.RouteRole;

/** Who may call a route. */
enum Access implements RouteRole { PUBLIC, ADMIN, INSTRUCTOR, STUDENT }
