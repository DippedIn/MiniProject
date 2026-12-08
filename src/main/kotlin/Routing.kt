package com.example

import io.ktor.http.ContentType
import io.ktor.server.application.*
import io.ktor.server.http.content.*
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Application.configureRouting() {
    loadCheckIns()
    routing {
        get("/") {
            call.respondText(page(tick(), call.parameters["month"]), ContentType.Text.Html)
        }

        post("/control") {
            val form = call.receiveParameters()
            if (form["action"] == "set") {
                setDebugTime(form["date"], form["hour"], form["minute"])
            }
            call.respondRedirect("/")
        }

        post("/check-in") {
            call.receiveParameters()["session"]?.let(::checkIn)
            call.respondRedirect("/")
        }

        post("/reset") {
            resetCheckIns()
            call.respondRedirect("/")
        }

        staticResources("/", "static")
    }
}
