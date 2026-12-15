package no.nav.helsemelding.ediadapter.server.plugin

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.call.body
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.ContentType.Application.Json
import io.ktor.http.HttpHeaders.Accept
import io.ktor.http.HttpHeaders.XCorrelationId
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode.Companion.Accepted
import io.ktor.http.HttpStatusCode.Companion.BadRequest
import io.ktor.http.HttpStatusCode.Companion.Forbidden
import io.ktor.http.HttpStatusCode.Companion.InternalServerError
import io.ktor.http.HttpStatusCode.Companion.Locked
import io.ktor.http.HttpStatusCode.Companion.NoContent
import io.ktor.http.HttpStatusCode.Companion.NotFound
import io.ktor.http.HttpStatusCode.Companion.OK
import io.ktor.http.HttpStatusCode.Companion.Unauthorized
import io.ktor.http.HttpStatusCode.Companion.UnsupportedMediaType
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.fullPath
import io.ktor.http.headersOf
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.readLineStrict
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import no.nav.helsemelding.ediadapter.model.v3.AppRecError
import no.nav.helsemelding.ediadapter.model.v3.AppRecStatus.REJECTED
import no.nav.helsemelding.ediadapter.model.v3.AppRecTransportMetadataOverrides
import no.nav.helsemelding.ediadapter.model.v3.DeleteNotificationsRequest
import no.nav.helsemelding.ediadapter.model.v3.GetNotificationsResponse
import no.nav.helsemelding.ediadapter.model.v3.GetStatusResponse
import no.nav.helsemelding.ediadapter.model.v3.GetUnreadNotificationsResponse
import no.nav.helsemelding.ediadapter.model.v3.MarkAsDownloadedRequest
import no.nav.helsemelding.ediadapter.model.v3.MessageTransportMetadataOverrides
import no.nav.helsemelding.ediadapter.model.v3.MshApiProblemDetails
import no.nav.helsemelding.ediadapter.model.v3.SetMshConfigurationsRequest
import no.nav.helsemelding.ediadapter.server.config
import no.nav.helsemelding.ediadapter.server.model.PostAppRecRequest
import no.nav.helsemelding.ediadapter.server.model.PostMessageRequest
import org.slf4j.LoggerFactory
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import io.ktor.http.HttpHeaders.ContentType as ContentTypeHeader
import kotlinx.serialization.json.Json as JsonUtil

private const val ROOT_V3 = "/api/v3"
private const val V3_MESSAGE_ID = "70104e29-d573-4578-9ac7-1383410fffc3"
private val jsonHeaders = headersOf(ContentTypeHeader, "application/json")

class RoutesV3Spec : StringSpec(
    {
        "GET /notifications forwards her ids, offset and page size" {
            val payload =
                """{
                    "notifications": [
                        {
                            "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                            "relatedMessageId": "$V3_MESSAGE_ID",
                            "type": "MessageDeliveryStateUpdated",
                            "notificationReceiverHerId": 42,
                            "offset": 2147483647
                        }
                    ]
                }"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications?HerIds=42&HerIds=1337&Offset=2147483646&NotificationsToFetch=1000"
                respond(payload, headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response =
                    client.get("$ROOT_V3/notifications?herIds=42&herIds=1337&offset=2147483646&notificationsToFetch=1000")

                response.status shouldBe OK
                response.bodyAsText() shouldBe payload
                response.body<GetNotificationsResponse>().notifications.single().offset shouldBe 2147483647L
            }
        }

        "GET /notifications with offset zero uses default page size" {
            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications?HerIds=42&Offset=0"
                respond("""{"notifications":[]}""", headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications?herIds=42&offset=0")

                response.status shouldBe OK
                response.bodyAsText() shouldBe """{"notifications":[]}"""
            }
        }

        "GET /notifications without her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?offset=0")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with blank her id returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=&offset=0")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with non-numeric her id returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=invalid&offset=0")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with her id exceeding Int range returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=2147483648&offset=0")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with duplicate her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42&herIds=42&offset=0")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications without offset returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with blank offset returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42&offset=")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with negative offset returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42&offset=-1")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with non-numeric offset returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42&offset=invalid")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with notifications to fetch (0) returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42&offset=0&notificationsToFetch=0")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with notifications to fetch (1001) returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42&offset=0&notificationsToFetch=1001")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with non-numeric notifications to fetch returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42&offset=0&notificationsToFetch=invalid")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with blank notifications to fetch returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications?herIds=42&offset=0&notificationsToFetch=")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications"
            }
        }

        "GET /notifications with more than 1500 her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val query = (1..1501).joinToString("&") { id -> "herIds=$id" }
                val response = client.get("$ROOT_V3/notifications?$query&offset=0")

                response.status shouldBe BadRequest
            }
        }

        "GET /notifications/unread without notifications to fetch returns 200" {
            val payload =
                """{
                    "unreadNotifications": [
                        {
                            "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                            "type": "NewMessage",
                            "notificationReceiverHerId": 42
                        }
                    ]
                }"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications/unread?HerIds=42&HerIds=1337"
                request.method shouldBe HttpMethod.Get
                respond(payload, headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&herIds=1337")

                response.status shouldBe OK
                response.bodyAsText() shouldBe payload
                val notification = response.body<GetUnreadNotificationsResponse>().unreadNotifications.single()

                notification.notificationReceiverHerId shouldBe 42
            }
        }

        "GET /notifications/unread with notifications to fetch (1) returns 200" {
            val payload =
                """{
                    "unreadNotifications": [
                        {
                            "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                            "type": "NewMessage",
                            "notificationReceiverHerId": 42
                        }
                    ]
                }"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications/unread?HerIds=42&HerIds=1337&NotificationsToFetch=1"
                request.method shouldBe HttpMethod.Get
                respond(payload, headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&herIds=1337&notificationsToFetch=1")

                response.status shouldBe OK
                response.bodyAsText() shouldBe payload
                val notification = response.body<GetUnreadNotificationsResponse>().unreadNotifications.single()

                notification.notificationReceiverHerId shouldBe 42
            }
        }

        "GET /notifications/unread with notifications to fetch (1000) returns 200" {
            val payload =
                """{
                    "unreadNotifications": [
                        {
                            "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                            "type": "NewMessage",
                            "notificationReceiverHerId": 42
                        }
                    ]
                }"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications/unread?HerIds=42&HerIds=1337&NotificationsToFetch=1000"
                request.method shouldBe HttpMethod.Get
                respond(payload, headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response =
                    client.get("$ROOT_V3/notifications/unread?herIds=42&herIds=1337&notificationsToFetch=1000")

                response.status shouldBe OK
                response.bodyAsText() shouldBe payload
                val notification = response.body<GetUnreadNotificationsResponse>().unreadNotifications.single()

                notification.notificationReceiverHerId shouldBe 42
            }
        }

        "GET /notifications/unread with no unread notifications returns 200" {
            val payload = """{"unreadNotifications":[]}"""
            val ediClientV3 = fakeEdiClient { respond(payload, headers = jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42")

                response.status shouldBe OK
                response.bodyAsText() shouldBe payload
            }
        }

        "GET /notifications/unread without her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with blank her id returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with non-numeric her id returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=invalid")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with her id exceeding Int range returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=2147483648")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with duplicate her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&herIds=42")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with more than 1500 her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread") {
                    url { parameters.appendAll("herIds", (1..1501).map { it.toString() }) }
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with 1500 her ids returns 200" {
            val ediClientV3 = fakeEdiClient { request ->
                request.url.parameters.getAll("HerIds") shouldBe (1..1500).map { it.toString() }
                respond("""{"unreadNotifications":[]}""", headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread") {
                    url { parameters.appendAll("herIds", (1..1500).map { it.toString() }) }
                }

                response.status shouldBe OK
            }
        }

        "GET /notifications/unread returns 400" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 400,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, BadRequest, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42")

                response.status shouldBe BadRequest
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread returns 401" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 401,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Unauthorized, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42")

                response.status shouldBe Unauthorized
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread returns 403" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 403,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Forbidden, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42")

                response.status shouldBe Forbidden
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread returns 423" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 423,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Locked, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42")

                response.status shouldBe Locked
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread returns 500" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 500,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, InternalServerError, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42")

                response.status shouldBe InternalServerError
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread/stream without her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread/stream?")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread/stream"
            }
        }

        "GET /notifications/unread/stream with blank her id returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread/stream"
            }
        }

        "GET /notifications/unread/stream with non-numeric her id returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=invalid")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread/stream"
            }
        }

        "GET /notifications/unread/stream with her id exceeding Int range returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=2147483648")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread/stream"
            }
        }

        "GET /notifications/unread/stream with duplicate her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=42&herIds=42")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread/stream"
            }
        }

        "GET /notifications/unread/stream with more than 1500 her ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread/stream") {
                    url { parameters.appendAll("herIds", (1..1501).map { it.toString() }) }
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread/stream"
            }
        }

        "GET /notifications/unread/stream with 1500 her ids returns 200" {
            val ediClientV3 = fakeEdiClient { request ->
                request.url.parameters.getAll("HerIds") shouldBe (1..1500).map { it.toString() }
                respond("", headers = headersOf(ContentTypeHeader, "text/event-stream"))
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread/stream") {
                    url { parameters.appendAll("herIds", (1..1500).map { it.toString() }) }
                }

                response.status shouldBe OK
            }
        }

        "GET /notifications/unread/stream returns 400" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 400,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, BadRequest, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=42")

                response.status shouldBe BadRequest
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread/stream returns 401" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 401,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Unauthorized, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=42")

                response.status shouldBe Unauthorized
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread/stream returns 403" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 403,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Forbidden, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=42")

                response.status shouldBe Forbidden
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread/stream returns 423" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 423,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Locked, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=42")

                response.status shouldBe Locked
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread/stream returns 500" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 500,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, InternalServerError, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread/stream?herIds=42")

                response.status shouldBe InternalServerError
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "GET /notifications/unread with blank notifications to fetch returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&notificationsToFetch=")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with notifications to fetch (0) returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&notificationsToFetch=0")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with notifications to fetch (1001) returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&notificationsToFetch=1001")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with non-numeric notifications to fetch returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&notificationsToFetch=invalid")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with notifications to fetch exceeding Int range returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&notificationsToFetch=2147483648")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/unread"
            }
        }

        "GET /notifications/unread with offset and unknown query parameters forwards only her ids and returns 200" {
            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications/unread?HerIds=42"
                respond("""{"unreadNotifications":[]}""", headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/unread?herIds=42&offset=invalid&unknown=value")

                response.status shouldBe OK
                response.bodyAsText() shouldBe """{"unreadNotifications":[]}"""
            }
        }

        "GET /notifications/unread/stream requests and forwards heartbeat events" {
            val payload = "event: connected\ndata:\n\nevent: heartbeat\ndata:\n\nevent: notification\ndata: {\"notificationReceiverHerId\":42}\n\n"
            val ediClientV3 = fakeEdiClient { request ->
                request.method shouldBe HttpMethod.Get
                request.url.fullPath shouldBe "/notifications/unread/stream?HerIds=42&HerIds=1337&IncludeHeartbeat=true"
                request.shouldHaveConfiguredSseIdleTimeout()
                request.headers[Accept] shouldBe "text/event-stream"
                respond(payload, headers = headersOf(ContentTypeHeader, "text/event-stream"))
            }

            ediClientV3.use {
                withStreamingServer(ediClientV3) { baseUrl ->
                    val response =
                        get("$baseUrl$ROOT_V3/notifications/unread/stream?herIds=42&herIds=1337&offset=invalid&notificationsToFetch=invalid")
                    response.status shouldBe OK
                    response.contentType() shouldBe ContentType.Text.EventStream
                    response.bodyAsText() shouldBe payload
                }
            }
        }

        "POST /notifications/delete returns 204" {
            val payload =
                """{
                    "notificationIds": [
                        "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                        "c5e6b600-78ef-4d2a-ad5e-e4b64e3f5230"
                    ]
                }"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications/delete"
                request.method shouldBe HttpMethod.Post
                request.body<DeleteNotificationsRequest>() shouldBe JsonUtil.decodeFromString<DeleteNotificationsRequest>(
                    payload
                )
                request.body.contentType shouldBe Json
                respond("", NoContent)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody(payload)
                }

                response.status shouldBe NoContent
                response.bodyAsText() shouldBe ""
            }
        }

        "POST /notifications/delete with 1000 notification ids returns 204" {
            val request = DeleteNotificationsRequest(List(1000) { Uuid.random() })
            val ediClientV3 = fakeEdiClient { upstream ->
                upstream.body<DeleteNotificationsRequest>() shouldBe request
                respond("", NoContent)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody(JsonUtil.encodeToString(request))
                }

                response.status shouldBe NoContent
            }
        }

        "POST /notifications/delete with 1001 notification ids returns 400" {
            val request = DeleteNotificationsRequest(List(1001) { Uuid.random() })
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody(JsonUtil.encodeToString(request))
                }

                response.status shouldBe BadRequest
            }
        }

        "POST /notifications/delete with missing notification ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{}""")
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/delete"
            }
        }

        "POST /notifications/delete with null notification ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":null}""")
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/delete"
            }
        }

        "POST /notifications/delete with invalid notification id returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":["invalid"]}""")
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/delete"
            }
        }

        "POST /notifications/delete with duplicate notification ids returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":["17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9","17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"]}""")
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/delete"
            }
        }

        "POST /notifications/delete with malformed JSON returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""not json""")
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.instance shouldBe "$ROOT_V3/notifications/delete"
            }
        }

        "POST /notifications/delete with unsupported content type returns 415" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(ContentType.Text.Plain)
                    setBody("""{"notificationIds":[]}""")
                }

                response.status shouldBe UnsupportedMediaType
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 415
            }
        }

        "POST /notifications/delete returns 400" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 400,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, BadRequest, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":["17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"]}""")
                }

                response.status shouldBe BadRequest
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "POST /notifications/delete returns 401" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 401,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Unauthorized, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":["17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"]}""")
                }

                response.status shouldBe Unauthorized
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "POST /notifications/delete returns 403" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 403,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Forbidden, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":["17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"]}""")
                }

                response.status shouldBe Forbidden
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "POST /notifications/delete returns 423" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 423,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Locked, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":["17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"]}""")
                }

                response.status shouldBe Locked
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "POST /notifications/delete returns 500" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 500,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, InternalServerError, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":["17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"]}""")
                }

                response.status shouldBe InternalServerError
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }

        "POST /notifications/delete with empty notification ids returns 204" {
            val ediClientV3 = fakeEdiClient { request ->
                request.body<DeleteNotificationsRequest>() shouldBe DeleteNotificationsRequest(emptyList())
                respond("", NoContent)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/notifications/delete") {
                    contentType(Json)
                    setBody("""{"notificationIds":[]}""")
                }

                response.status shouldBe NoContent
            }
        }

        "GET /messages/{id} returns EDI response" {
            val payload =
                """{
                    "id": "$V3_MESSAGE_ID",
                    "receiverHerIds": [
                        42,
                        1337
                    ],
                    "businessDocumentMsgType": "SVAR_RTG"
                }"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/messages/$V3_MESSAGE_ID"
                request.method shouldBe HttpMethod.Get
                respond(payload, headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/messages/$V3_MESSAGE_ID")

                response.status shouldBe OK
                response.bodyAsText() shouldBe payload
            }
        }

        "GET /messages/{id}/document returns EDI response" {
            val payload =
                """{
                    "businessDocument": "PHhtbC8+",
                    "contentType": "application/xml",
                    "contentTransferEncoding": "base64"
                }"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/messages/$V3_MESSAGE_ID/business-document"
                request.method shouldBe HttpMethod.Get
                respond(payload, headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/messages/$V3_MESSAGE_ID/document")

                response.status shouldBe OK
                response.bodyAsText() shouldBe payload
            }
        }

        "GET /messages/{id}/status returns EDI response" {
            val appRecId = "68e60a2b-5990-408c-b99b-089d8657d6ed"
            val payload =
                """{
                    "statusList": [
                        {
                            "receiverHerId": 42,
                            "transportDeliveryState": "Abandoned",
                            "sent": true,
                            "apprecInfo": {
                                "appRecStatus": "Rejected",
                                "appRecErrorList": [
                                    {
                                        "errorCode": "E10",
                                        "details": null
                                    }
                                ],
                                "appRecId": "$appRecId"
                            }
                        }
                    ]
                }"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/messages/$V3_MESSAGE_ID/status"
                request.method shouldBe HttpMethod.Get
                respond(payload, headers = jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/messages/$V3_MESSAGE_ID/status")

                response.status shouldBe OK
                response.bodyAsText() shouldBe payload
                val status = response.body<GetStatusResponse>().statusList?.single()
                status!!.sent shouldBe true
                status.apprecInfo!!.appRecId shouldBe Uuid.parse(appRecId)
            }
        }

        "POST /messages adds configured application metadata and returns 202 from EDI response" {
            val payload = """{
                "businessDocument": "PHhtbC8+",
                "senderHerId": 42,
                "receiverHerIds": [
                    1337
                ],
                "contentType": "application/xml",
                "contentTransferEncoding": "base64",
                "messageTypeIdentificator": "DIALOG_HELSEFAGLIG",
                "transportMetadataOverrides": {
                    "cpaId": "test-cpa",
                    "conversationId": null,
                    "service": null,
                    "serviceType": null,
                    "action": null,
                    "senderRole": null,
                    "receiverRole": null,
                    "middlewareName": null,
                    "middlewareVersion": null,
                    "compressPayload": null
                }
            }"""
            val result = """{"id":"$V3_MESSAGE_ID"}"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/messages"
                request.method shouldBe HttpMethod.Post
                request.body<PostMessageRequest>() shouldBe PostMessageRequest(
                    businessDocument = "PHhtbC8+",
                    senderHerId = 42,
                    receiverHerIds = listOf(1337),
                    contentType = "application/xml",
                    contentTransferEncoding = "base64",
                    messageTypeIdentificator = "DIALOG_HELSEFAGLIG",
                    applicationName = config().nhn.applicationName.value,
                    applicationVersion = config().nhn.applicationVersion.value,
                    transportMetadataOverrides = MessageTransportMetadataOverrides(cpaId = "test-cpa")
                )
                respond(
                    result,
                    Accepted,
                    jsonHeaders
                )
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/messages") {
                    contentType(Json)
                    setBody(payload)
                }

                response.status shouldBe Accepted
                response.bodyAsText() shouldBe result
            }
        }

        "POST /messages/{id}/apprec adds configured application metadata and returns 202 from EDI response" {
            val payload = """{
                "appRecSenderHerId": 42,
                "appRecStatus": "Rejected",
                "appRecErrorList": [
                    {
                        "errorCode": "E10",
                        "details": null,
                        "description": null,
                        "oid": null
                    }
                ],
                "transportMetadataOverrides": {
                    "transportSenderHerId": 42,
                    "transportReceiverHerId": null,
                    "cpaId": null,
                    "conversationId": null,
                    "service": null,
                    "serviceType": null,
                    "action": null,
                    "senderRole": null,
                    "receiverRole": null,
                    "middlewareName": null,
                    "middlewareVersion": null,
                    "compressPayload": null
                }
            }"""
            val result = """{"id":"$V3_MESSAGE_ID"}"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/messages/$V3_MESSAGE_ID/apprec"
                request.method shouldBe HttpMethod.Post
                request.body<PostAppRecRequest>() shouldBe PostAppRecRequest(
                    appRecSenderHerId = 42,
                    appRecStatus = REJECTED,
                    appRecErrorList = listOf(AppRecError("E10", null, null, null)),
                    applicationName = config().nhn.applicationName.value,
                    applicationVersion = config().nhn.applicationVersion.value,
                    transportMetadataOverrides = AppRecTransportMetadataOverrides(transportSenderHerId = 42)
                )
                respond(
                    result,
                    Accepted,
                    jsonHeaders
                )
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.post("$ROOT_V3/messages/$V3_MESSAGE_ID/apprec") {
                    contentType(Json)
                    setBody(payload)
                }

                response.status shouldBe Accepted
                response.bodyAsText() shouldBe result
            }
        }

        "PUT /messages/{id}/downloaded forwards request body and returns 204 from EDI response" {
            val payload = """{"receiverHerId":42}"""
            val result = ""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/messages/$V3_MESSAGE_ID/downloaded"
                request.method shouldBe HttpMethod.Put
                request.body<MarkAsDownloadedRequest>() shouldBe JsonUtil.decodeFromString<MarkAsDownloadedRequest>(
                    payload
                )
                respond(
                    result,
                    NoContent,
                    jsonHeaders
                )
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.put("$ROOT_V3/messages/$V3_MESSAGE_ID/downloaded") {
                    contentType(Json)
                    setBody(payload)
                }

                response.status shouldBe NoContent
                response.bodyAsText() shouldBe result
            }
        }

        "PUT /mshconfigurations forwards request body and returns 204 from EDI response" {
            val payload = """{
                "configurations": [
                    {
                        "herId": 42,
                        "receiveNotificationChannel": "Api",
                        "clientLocked": false,
                        "rejectMessageFilters": {
                            "MessageFunction": [
                                "SVAR_RTG"
                            ]
                        }
                    }
                ]
            }"""
            val result = ""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/mshconfigurations"
                request.method shouldBe HttpMethod.Put
                request.body<SetMshConfigurationsRequest>() shouldBe JsonUtil.decodeFromString<SetMshConfigurationsRequest>(
                    payload
                )
                respond(
                    result,
                    NoContent,
                    jsonHeaders
                )
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.put("$ROOT_V3/mshconfigurations") {
                    contentType(Json)
                    setBody(payload)
                }

                response.status shouldBe NoContent
                response.bodyAsText() shouldBe result
            }
        }

        "DELETE /mshconfigurations with multiple her ids returns 204 from EDI response" {
            val ediClientV3 = fakeEdiClient { request ->
                request.method shouldBe HttpMethod.Delete
                request.url.fullPath shouldBe "/mshconfigurations?HerIds=42&HerIds=1337"
                respond("", NoContent)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.delete("$ROOT_V3/mshconfigurations?herIds=42&herIds=1337")

                response.status shouldBe NoContent
                response.bodyAsText() shouldBe ""
            }
        }

        "GET /messages/{id} preserves 400 problem details from EDI response" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 400,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, BadRequest, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/messages/$V3_MESSAGE_ID")

                response.status shouldBe BadRequest
                response.bodyAsText() shouldBe problem
            }
        }

        "GET /messages/{id} preserves 403 problem details from EDI response" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 403,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Forbidden, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/messages/$V3_MESSAGE_ID")

                response.status shouldBe Forbidden
                response.bodyAsText() shouldBe problem
            }
        }

        "GET /messages/{id} preserves 404 problem details from EDI response" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 404,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, NotFound, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/messages/$V3_MESSAGE_ID")

                response.status shouldBe NotFound
                response.bodyAsText() shouldBe problem
            }
        }

        "GET /messages/{id} preserves 423 problem details from EDI response" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 423,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, Locked, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/messages/$V3_MESSAGE_ID")

                response.status shouldBe Locked
                response.bodyAsText() shouldBe problem
            }
        }

        "GET /messages/{id} preserves 500 problem details from EDI response" {
            val problem =
                """{
                    "title": "NHN error",
                    "status": 500,
                    "errorCode": 1210,
                    "requestId": "nhn-request-id"
                }"""

            val ediClientV3 = fakeEdiClient { respond(problem, InternalServerError, jsonHeaders) }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/messages/$V3_MESSAGE_ID")

                response.status shouldBe InternalServerError
                response.bodyAsText() shouldBe problem
            }
        }

        "POST /messages with empty JSON object returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/messages") {
                    contentType(Json)
                    setBody("{}")
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
            }
        }

        "POST /messages with malformed JSON returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/messages") {
                    contentType(Json)
                    setBody("not json")
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
            }
        }

        "POST /messages with missing required V3 fields returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/messages") {
                    contentType(Json)
                    setBody(
                        """{
                            "businessDocument": "PHhtbC8+",
                            "contentType": "application/xml",
                            "contentTransferEncoding": "base64"
                        }"""
                    )
                }

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
            }
        }

        "POST /messages with unsupported content type returns 415" {
            val payload = """{
                "businessDocument": "PHhtbC8+",
                "senderHerId": 42,
                "receiverHerIds": [
                    1337
                ],
                "contentType": "application/xml",
                "contentTransferEncoding": "base64",
                "messageTypeIdentificator": "DIALOG_HELSEFAGLIG",
                "transportMetadataOverrides": {
                    "cpaId": "test-cpa",
                    "conversationId": null,
                    "service": null,
                    "serviceType": null,
                    "action": null,
                    "senderRole": null,
                    "receiverRole": null,
                    "middlewareName": null,
                    "middlewareVersion": null,
                    "compressPayload": null
                }
            }"""

            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.post("$ROOT_V3/messages") {
                    contentType(ContentType.Text.Plain)
                    setBody(payload)
                }

                response.status shouldBe UnsupportedMediaType
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 415
            }
        }

        "GET /notifications/stream returns sanitized 500 on unexpected exception" {
            val ediClientV3 = fakeEdiClient { throw IllegalStateException("Internal connection detail") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/stream?herIds=42")

                response.status shouldBe InternalServerError
                val problem = response.body<MshApiProblemDetails>()

                problem.title shouldBe "Internal Server Error"
                problem.detail shouldBe null
                problem.stackTrace shouldBe null
            }
        }

        "GET /notifications/stream with negative offset returns 400" {
            val ediClientV3 = fakeEdiClient { error("Should not be called") }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)
                client = createJsonEnabledClient()

                val response = client.get("$ROOT_V3/notifications/stream?herIds=42&offset=-1")

                response.status shouldBe BadRequest
                val problem = response.body<MshApiProblemDetails>()

                problem.status shouldBe 400
                problem.detail shouldBe "Offset must be a non-negative 32-bit integer"
                problem.instance shouldBe "$ROOT_V3/notifications/stream"
            }
        }

        "GET /notifications/stream forwards her ids, offset and SSE accept header and requests heartbeats" {
            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications/stream?HerIds=42&Offset=41&IncludeHeartbeat=true"
                request.shouldHaveConfiguredSseIdleTimeout()
                request.headers[Accept] shouldBe "text/event-stream"
                respond("", headers = headersOf(ContentTypeHeader, "text/event-stream"))
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/stream?herIds=42&offset=41")

                response.status shouldBe OK
                response.contentType() shouldBe ContentType.Text.EventStream
            }
        }

        "GET /notifications/stream forwards events before the EDI stream finishes" {
            val firstEventRead = CompletableDeferred<Unit>()
            val stream = ByteChannel(autoFlush = true)
            launch {
                stream.writeStringUtf8("event: notification\ndata: {\"offset\":42}\n\n")
                withTimeout(10000.milliseconds) { firstEventRead.await() }
                stream.writeStringUtf8("event: notification\ndata: {\"offset\":43}\n\n")
                stream.close()
            }
            val ediClientV3 = fakeEdiClient {
                respond(stream, headers = headersOf(ContentTypeHeader, "text/event-stream"))
            }

            ediClientV3.use {
                withStreamingServer(ediClientV3) { baseUrl ->
                    withTimeout(10000.milliseconds) {
                        prepareGet("$baseUrl$ROOT_V3/notifications/stream?herIds=42&offset=41").execute { response ->
                            val body = response.bodyAsChannel()
                            body.readLineStrict() shouldBe "event: notification"
                            body.readLineStrict() shouldBe "data: {\"offset\":42}"
                            body.readLineStrict() shouldBe ""
                            firstEventRead.complete(Unit)
                            body.readLineStrict() shouldBe "event: notification"
                            body.readLineStrict() shouldBe "data: {\"offset\":43}"
                        }
                    }
                }
            }
        }

        listOf("notifications/stream", "notifications/unread/stream").forEach { path ->
            "GET /$path closes a silent upstream call when the client disconnects" {
                val upstreamClosed = CompletableDeferred<Unit>()
                val stream = ByteChannel(autoFlush = true)
                stream.writeStringUtf8(": connected\n\n")
                val ediClientV3 = fakeEdiClient {
                    respond(stream, headers = headersOf(ContentTypeHeader, "text/event-stream")).also { response ->
                        response.callContext.job.invokeOnCompletion { upstreamClosed.complete(Unit) }
                    }
                }

                val entries = captureStreamLogs { streamId ->
                    ediClientV3.use {
                        withStreamingServer(ediClientV3) { baseUrl ->
                            withTimeout(10.seconds) {
                                val request = prepareGet("$baseUrl$ROOT_V3/$path?herIds=42") {
                                    header(XCorrelationId, streamId)
                                }
                                request.execute { response ->
                                    val body = response.bodyAsChannel()
                                    body.readLineStrict() shouldBe ": connected"
                                    body.readLineStrict() shouldBe ""
                                    upstreamClosed.isCompleted shouldBe false
                                    response.cancel("Client disconnected")
                                }

                                upstreamClosed.await()
                                stream.isClosedForRead shouldBe true
                            }
                        }
                    }
                }
                entries.count { "SSE cancelled" in it.formattedMessage } shouldBe 1
            }
        }

        "GET /notifications/stream closes without a JSON error when upstream fails after an event" {
            val stream = ByteChannel(autoFlush = true)
            stream.writeStringUtf8("event: notification\ndata: {\"offset\":42}\n\n")
            val ediClientV3 = fakeEdiClient {
                respond(stream, headers = headersOf(ContentTypeHeader, "text/event-stream"))
            }

            ediClientV3.use {
                withStreamingServer(ediClientV3) { baseUrl ->
                    withTimeout(10000.milliseconds) {
                        prepareGet("$baseUrl$ROOT_V3/notifications/stream?herIds=42").execute { response ->
                            response.status shouldBe OK
                            response.contentType() shouldBe ContentType.Text.EventStream
                            val body = response.bodyAsChannel()
                            body.readLineStrict() shouldBe "event: notification"
                            body.readLineStrict() shouldBe "data: {\"offset\":42}"
                            body.readLineStrict() shouldBe ""

                            stream.cancel(IOException("Upstream stream failed"))

                            val remaining = StringBuilder()
                            try {
                                val buffer = ByteArray(1024)
                                while (true) {
                                    val count = body.readAvailable(buffer)
                                    if (count == -1) break
                                    remaining.append(buffer.decodeToString(0, count))
                                }
                            } catch (_: IOException) {
                                // A disconnected stream can surface as EOF or a transport error.
                            }
                            remaining.toString() shouldBe ""
                        }
                    }
                }
            }
        }

        "handleV3Stream logs cancellation once and propagates it" {
            val cancellation = CancellationException("Stop the stream")
            val entries = captureStreamLogs { streamId ->
                testApplication {
                    routing {
                        get("/stream") {
                            shouldThrow<CancellationException> {
                                handleV3Stream { throw cancellation }
                            } shouldBe cancellation
                            call.respond(NoContent)
                        }
                    }
                    client.get("/stream") { header(XCorrelationId, streamId) }.status shouldBe NoContent
                }
            }
            val entry = entries.single()
            entry.level shouldBe Level.INFO
            entry.formattedMessage shouldContain "SSE cancelled while opening the NHN connection"
        }

        "GET /notifications/unread/stream logs a closed upstream channel's cause and stream id" {
            val source = ByteChannel().apply { cancel(IOException("upstream failed")) }
            val entries = withTimeout(10.seconds) {
                captureStreamLogs { streamId -> requestUnreadStream(source, streamId) }
            }

            entries.any {
                it.level.isGreaterOrEqual(Level.WARN) &&
                    "reading from NHN" in it.formattedMessage &&
                    "IOException" in it.formattedMessage
            } shouldBe true
            entries.none { "NHN EOF" in it.formattedMessage } shouldBe true
        }

        "GET /notifications/stream without offset preserves EDI error as JSON" {
            val problem = """{"status":423,"title":"Locked"}"""

            val ediClientV3 = fakeEdiClient { request ->
                request.url.fullPath shouldBe "/notifications/stream?HerIds=42&IncludeHeartbeat=true"
                respond(problem, Locked, jsonHeaders)
            }

            testApplication {
                installExternalRoutes(ediClientV3 = ediClientV3)

                val response = client.get("$ROOT_V3/notifications/stream?herIds=42")

                response.status shouldBe Locked
                response.bodyAsText() shouldBe problem
                response.contentType()?.withoutParameters() shouldBe Json
            }
        }
    }
)

private inline fun <reified T> HttpRequestData.body(): T = JsonUtil.decodeFromString((body as TextContent).text)

private fun HttpRequestData.shouldHaveConfiguredSseIdleTimeout() {
    val expectedMillis = config().httpClient.sseIdleTimeout.inWholeMilliseconds
    getCapabilityOrNull(HttpTimeoutCapability)?.socketTimeoutMillis shouldBe expectedMillis
}

private suspend fun requestUnreadStream(source: ByteChannel, streamId: String) {
    fakeEdiClient { respond(source, headers = headersOf(ContentTypeHeader, "text/event-stream")) }.use { upstream ->
        withStreamingServer(upstream) { baseUrl ->
            try {
                get("$baseUrl$ROOT_V3/notifications/unread/stream?herIds=42") {
                    header(XCorrelationId, streamId)
                }
                    .bodyAsText()
            } catch (_: IOException) {
                // Netty may close the connection before sending headers.
            }
        }
    }
}

private suspend fun captureStreamLogs(request: suspend (String) -> Unit): List<ILoggingEvent> {
    val streamId = Uuid.random().toString()
    val logger = LoggerFactory.getLogger(RoutesV3Spec::class.java.packageName) as Logger
    val appender = ListAppender<ILoggingEvent>().apply { start() }
    logger.addAppender(appender)
    try {
        request(streamId)
    } finally {
        logger.detachAppender(appender)
        appender.stop()
    }
    return appender.list.filter { "streamId=$streamId" in it.formattedMessage }
}
