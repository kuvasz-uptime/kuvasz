package com.kuvaszuptime.kuvasz.security

import io.micronaut.http.HttpRequest
import io.micronaut.web.router.RouteAttributes
import io.micronaut.web.router.UriRouteInfo

fun HttpRequest<*>.isRoutedTo(pathTemplate: String): Boolean =
    RouteAttributes.getRouteInfo(this)
        .map { (it as? UriRouteInfo<*, *>)?.uriMatchTemplate?.toString() == pathTemplate }
        .orElse(false)
