package no.nav.helsemelding.ediadapter.model.v3

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlin.time.Instant
import kotlin.uuid.Uuid

class SerializationSpec : StringSpec(
    {
        "AppRecError serializes and deserializes all fields" {
            assertSerialization(
                AppRecError("E10", "Invalid document", "Validation failed", "8221"),
                """
                {
                  "errorCode": "E10",
                  "details": "Invalid document",
                  "description": "Validation failed",
                  "oid": "8221"
                }
                """
            )
        }

        "ApprecInfo serializes and deserializes all fields" {
            assertSerialization(
                ApprecInfo(
                    appRecStatus = AppRecStatus.REJECTED,
                    appRecErrorList = listOf(AppRecError("E10", "Invalid document")),
                    appRecId = Uuid.parse("17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9")
                ),
                """
                {
                  "appRecStatus": "Rejected",
                  "appRecErrorList": [
                    {
                      "errorCode": "E10",
                      "details": "Invalid document"
                    }
                  ],
                  "appRecId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"
                }
                """
            )
        }

        "MessageTransportMetadataOverrides serializes and deserializes all fields" {
            assertSerialization(
                MessageTransportMetadataOverrides(
                    cpaId = "cpa",
                    conversationId = "conversation",
                    service = "service",
                    serviceType = "type",
                    action = "action",
                    senderRole = "sender",
                    receiverRole = "receiver",
                    middlewareName = "middleware",
                    middlewareVersion = "1.0",
                    compressPayload = false
                ),
                """
                {
                  "cpaId": "cpa",
                  "conversationId": "conversation",
                  "service": "service",
                  "serviceType": "type",
                  "action": "action",
                  "senderRole": "sender",
                  "receiverRole": "receiver",
                  "middlewareName": "middleware",
                  "middlewareVersion": "1.0",
                  "compressPayload": false
                }
                """
            )
        }

        "AppRecTransportMetadataOverrides serializes and deserializes all fields" {
            assertSerialization(
                AppRecTransportMetadataOverrides(
                    transportSenderHerId = 123,
                    transportReceiverHerId = 456,
                    cpaId = "cpa",
                    conversationId = "conversation",
                    service = "service",
                    serviceType = "type",
                    action = "action",
                    senderRole = "sender",
                    receiverRole = "receiver",
                    middlewareName = "middleware",
                    middlewareVersion = "1.0",
                    compressPayload = false
                ),
                """
                {
                  "transportSenderHerId": 123,
                  "transportReceiverHerId": 456,
                  "cpaId": "cpa",
                  "conversationId": "conversation",
                  "service": "service",
                  "serviceType": "type",
                  "action": "action",
                  "senderRole": "sender",
                  "receiverRole": "receiver",
                  "middlewareName": "middleware",
                  "middlewareVersion": "1.0",
                  "compressPayload": false
                }
                """
            )
        }

        "GetMessageResponse serializes and deserializes all fields" {
            assertSerialization(
                GetMessageResponse(
                    id = Uuid.parse("733be787-0ad0-475a-98b7-00512caa9ccb"),
                    senderHerId = 123,
                    receiverHerIds = listOf(456, 789),
                    businessDocumentId = "document-id",
                    businessDocumentGenDate = Instant.parse("2026-05-08T08:32:15.310Z"),
                    businessDocumentMsgType = "message-type",
                    contentType = "application/xml"
                ),
                """
                {
                  "id": "733be787-0ad0-475a-98b7-00512caa9ccb",
                  "senderHerId": 123,
                  "receiverHerIds": [
                    456,
                    789
                  ],
                  "businessDocumentId": "document-id",
                  "businessDocumentGenDate": "2026-05-08T08:32:15.310Z",
                  "businessDocumentMsgType": "message-type",
                  "contentType": "application/xml"
                }
                """
            )
        }

        "GetMessageResponse interprets GenDate with offsets and Oslo local time" {
            listOf("2026-05-08T08:32:15", "2026-05-08T08:32:15+02:00", "2026-05-08T06:32:15Z").forEach { date ->
                val response = Json.decodeFromString<GetMessageResponse>(
                    """{"id":"733be787-0ad0-475a-98b7-00512caa9ccb","businessDocumentGenDate":"$date"}"""
                )
                response.businessDocumentGenDate shouldBe Instant.parse("2026-05-08T06:32:15Z")
            }
        }

        "Notification serializes and deserializes all fields" {
            assertSerialization(
                Notification(
                    notificationId = Uuid.parse("17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"),
                    relatedMessageId = Uuid.parse("733be787-0ad0-475a-98b7-00512caa9ccb"),
                    type = NotificationType.NEW_MESSAGE,
                    notificationReceiverHerId = 456,
                    notificationTriggeredByHerId = 123,
                    description = "New message received",
                    createdAt = Instant.parse("2026-05-08T08:32:15.310Z"),
                    offset = 2147483647
                ),
                """
                {
                  "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                  "relatedMessageId": "733be787-0ad0-475a-98b7-00512caa9ccb",
                  "type": "NewMessage",
                  "notificationReceiverHerId": 456,
                  "notificationTriggeredByHerId": 123,
                  "description": "New message received",
                  "createdAt": "2026-05-08T08:32:15.310Z",
                  "offset": 2147483647
                }
                """
            )
        }

        "GetNotificationsResponse serializes and deserializes all fields" {
            assertSerialization(
                GetNotificationsResponse(
                    listOf(
                        Notification(
                            notificationId = Uuid.parse("17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"),
                            type = NotificationType.NEW_MESSAGE,
                            notificationReceiverHerId = 456,
                            offset = 0
                        )
                    )
                ),
                """
                {
                  "notifications": [
                    {
                      "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                      "type": "NewMessage",
                      "notificationReceiverHerId": 456,
                      "offset": 0
                    }
                  ]
                }
                """
            )
        }

        "UnreadNotification serializes and deserializes new message metadata" {
            assertSerialization(
                UnreadNotification(
                    notificationId = Uuid.parse("17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"),
                    relatedMessageId = Uuid.parse("733be787-0ad0-475a-98b7-00512caa9ccb"),
                    type = NotificationType.NEW_MESSAGE,
                    notificationReceiverHerId = 456,
                    notificationTriggeredByHerId = 123,
                    description = "New message received",
                    createdAt = Instant.parse("2026-05-08T08:32:15.310Z"),
                    metadataForNewMessage = MetadataForNewMessage(
                        businessDocumentMsgId = Uuid.parse("b989db28-4efb-42ca-8efd-2d342fc281db"),
                        businessDocumentGenDate = Instant.parse("2026-05-08T08:32:15Z"),
                        businessDocumentMsgType = "SVAR_RTG",
                        businessDocumentContentType = "application/xml"
                    )
                ),
                """
                {
                  "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                  "relatedMessageId": "733be787-0ad0-475a-98b7-00512caa9ccb",
                  "type": "NewMessage",
                  "notificationReceiverHerId": 456,
                  "notificationTriggeredByHerId": 123,
                  "description": "New message received",
                  "createdAt": "2026-05-08T08:32:15.310Z",
                  "metadataForNewMessage": {
                    "businessDocumentMsgId": "b989db28-4efb-42ca-8efd-2d342fc281db",
                    "businessDocumentGenDate": "2026-05-08T08:32:15Z",
                    "businessDocumentMsgType": "SVAR_RTG",
                    "businessDocumentContentType": "application/xml"
                  }
                }
                """
            )
        }

        "MetadataForNewMessage accepts GenDate with an offset or as Oslo local time" {
            listOf("2026-05-08T10:32:15+02:00", "2026-05-08T10:32:15").forEach { date ->
                val metadata = Json.decodeFromString<MetadataForNewMessage>(
                    """{"businessDocumentGenDate":"$date"}"""
                )
                metadata.businessDocumentGenDate shouldBe Instant.parse("2026-05-08T08:32:15Z")
            }
        }

        "MetadataForNewMessage accepts null business document ID and GenDate" {
            Json.decodeFromString<MetadataForNewMessage>(
                """{"businessDocumentMsgId":null,"businessDocumentGenDate":null}"""
            ) shouldBe MetadataForNewMessage()
        }

        "DeleteNotificationsRequest serializes and deserializes all fields" {
            assertSerialization(
                DeleteNotificationsRequest(
                    listOf(
                        Uuid.parse("17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"),
                        Uuid.parse("c5e6b600-78ef-4d2a-ad5e-e4b64e3f5230")
                    )
                ),
                """
                {
                  "notificationIds": [
                    "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                    "c5e6b600-78ef-4d2a-ad5e-e4b64e3f5230"
                  ]
                }
                """
            )
        }

        "GetUnreadNotificationsResponse decodes metadata for status updates" {
            val (sent, delivery, apprec) = Json.decodeFromString<GetUnreadNotificationsResponse>(
                """
                {
                  "unreadNotifications": [
                    {
                      "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                      "type": "MessageSentStateUpdated",
                      "notificationReceiverHerId": 456,
                      "metadataForMessageSentStateUpdated": {"receiverHerId": 123}
                    },
                    {
                      "notificationId": "733be787-0ad0-475a-98b7-00512caa9ccb",
                      "type": "MessageDeliveryStateUpdated",
                      "notificationReceiverHerId": 456,
                      "metadataForMessageDeliveryStateUpdated": {"transportDeliveryState": "Acknowledged"}
                    },
                    {
                      "notificationId": "09a3e316-a83b-4683-8059-1df4f682655b",
                      "type": "MessageApprecInfoUpdated",
                      "notificationReceiverHerId": 456,
                      "metadataForMessageApprecInfoUpdated": {
                        "appRecStatus": "Rejected",
                        "appRecErrorList": [{"errorCode": "E10", "details": null}],
                        "appRecMessageId": "c5e6b600-78ef-4d2a-ad5e-e4b64e3f5230"
                      }
                    }
                  ]
                }
                """
            ).unreadNotifications

            sent.metadataForMessageSentStateUpdated shouldBe MetadataForMessageSentStateUpdated(receiverHerId = 123)
            delivery.metadataForMessageDeliveryStateUpdated shouldBe MetadataForMessageDeliveryStateUpdated(DeliveryState.ACKNOWLEDGED)
            apprec.metadataForMessageApprecInfoUpdated shouldBe MetadataForMessageApprecInfoUpdated(
                appRecStatus = AppRecStatus.REJECTED,
                appRecErrorList = listOf(AppRecError(errorCode = "E10", details = null)),
                appRecMessageId = Uuid.parse("c5e6b600-78ef-4d2a-ad5e-e4b64e3f5230")
            )
        }

        "DeleteNotificationsRequest serializes and deserializes an empty list" {
            assertSerialization(
                DeleteNotificationsRequest(emptyList()),
                """
                {
                  "notificationIds": []
                }
                """
            )
        }

        "GetUnreadNotificationsResponse serializes and deserializes all fields" {
            assertSerialization(
                GetUnreadNotificationsResponse(
                    listOf(
                        UnreadNotification(
                            notificationId = Uuid.parse("17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"),
                            type = NotificationType.NEW_MESSAGE,
                            notificationReceiverHerId = 456
                        )
                    )
                ),
                """
                {
                  "unreadNotifications": [
                    {
                      "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                      "type": "NewMessage",
                      "notificationReceiverHerId": 456
                    }
                  ]
                }
                """
            )
        }

        "GetUnreadNotificationsResponse serializes and deserializes an empty list" {
            assertSerialization(
                GetUnreadNotificationsResponse(emptyList()),
                """
                {
                  "unreadNotifications": []
                }
                """
            )
        }

        "StatusInfo serializes and deserializes all fields" {
            assertSerialization(
                StatusInfo(456, DeliveryState.ACKNOWLEDGED, true, ApprecInfo(AppRecStatus.OK)),
                """
                {
                  "receiverHerId": 456,
                  "transportDeliveryState": "Acknowledged",
                  "sent": true,
                  "apprecInfo": {
                    "appRecStatus": "Ok"
                  }
                }
                """
            )
        }

        "GetStatusResponse serializes and deserializes all fields" {
            assertSerialization(
                GetStatusResponse(listOf(StatusInfo(456, DeliveryState.UNCONFIRMED, false))),
                """
                {
                  "statusList": [
                    {
                      "receiverHerId": 456,
                      "transportDeliveryState": "Unconfirmed",
                      "sent": false
                    }
                  ]
                }
                """
            )
        }

        "MarkAsDownloadedRequest serializes and deserializes all fields" {
            assertSerialization(
                MarkAsDownloadedRequest(456),
                """
                {
                  "receiverHerId": 456
                }
                """
            )
        }

        "MshApiProblemDetails serializes and deserializes all fields" {
            assertSerialization(
                MshApiProblemDetails(
                    type = "about:blank",
                    title = "Bad request",
                    status = 400,
                    detail = "Invalid receiver",
                    instance = "/messages",
                    errorCode = 100,
                    requestId = "request-id",
                    validationErrors = listOf("Receiver is required"),
                    stackTrace = "trace",
                    timestamp = "2026-05-08T08:32:15.31+00:00"
                ),
                """
                {
                  "type": "about:blank",
                  "title": "Bad request",
                  "status": 400,
                  "detail": "Invalid receiver",
                  "instance": "/messages",
                  "errorCode": 100,
                  "requestId": "request-id",
                  "validationErrors": [
                    "Receiver is required"
                  ],
                  "stackTrace": "trace",
                  "timestamp": "2026-05-08T08:32:15.31+00:00"
                }
                """
            )
        }

        "MshConfiguration serializes and deserializes all fields" {
            assertSerialization(
                MshConfiguration(123, ReceiveNotificationChannel.API, false, RejectMessageFilters(listOf("function"))),
                """
                {
                  "herId": 123,
                  "receiveNotificationChannel": "Api",
                  "clientLocked": false,
                  "rejectMessageFilters": {
                    "MessageFunction": [
                      "function"
                    ]
                  }
                }
                """
            )
        }

        "SetMshConfigurationsRequest serializes and deserializes all fields" {
            assertSerialization(
                SetMshConfigurationsRequest(listOf(MshConfiguration(123, ReceiveNotificationChannel.API))),
                """
                {
                  "configurations": [
                    {
                      "herId": 123,
                      "receiveNotificationChannel": "Api"
                    }
                  ]
                }
                """
            )
        }

        "RejectMessageFilters serializes and deserializes all fields" {
            assertSerialization(
                RejectMessageFilters(listOf("function", "another-function")),
                """
                {
                  "MessageFunction": [
                    "function",
                    "another-function"
                  ]
                }
                """
            )
        }

        "PingResponse serializes and deserializes all fields" {
            assertSerialization(
                PingResponse("pong", Instant.parse("2026-05-08T08:32:15.310Z")),
                """
                {
                  "response": "pong",
                  "timestampUtc": "2026-05-08T08:32:15.310Z"
                }
                """
            )
        }

        "PostAppRecRequest serializes and deserializes all fields" {
            assertSerialization(
                PostAppRecRequest(
                    appRecSenderHerId = 456,
                    appRecStatus = AppRecStatus.REJECTED,
                    appRecErrorList = listOf(AppRecError("E10", "Invalid document")),
                    transportMetadataOverrides = AppRecTransportMetadataOverrides(transportSenderHerId = 456)
                ),
                """
                {
                  "appRecSenderHerId": 456,
                  "appRecStatus": "Rejected",
                  "appRecErrorList": [
                    {
                      "errorCode": "E10",
                      "details": "Invalid document"
                    }
                  ],
                  "transportMetadataOverrides": {
                    "transportSenderHerId": 456
                  }
                }
                """
            )
        }

        "PostMessageRequest serializes and deserializes all fields" {
            assertSerialization(
                PostMessageRequest(
                    businessDocument = "<Document>æøå</Document>",
                    senderHerId = 123,
                    receiverHerIds = listOf(456, 789),
                    contentType = "application/xml",
                    contentTransferEncoding = "8bit",
                    messageTypeIdentificator = "message-type",
                    transportMetadataOverrides = MessageTransportMetadataOverrides(compressPayload = true)
                ),
                """
                {
                  "businessDocument": "<Document>æøå</Document>",
                  "senderHerId": 123,
                  "receiverHerIds": [
                    456,
                    789
                  ],
                  "contentType": "application/xml",
                  "contentTransferEncoding": "8bit",
                  "messageTypeIdentificator": "message-type",
                  "transportMetadataOverrides": {
                    "compressPayload": true
                  }
                }
                """
            )
        }

        "PostMessageResponse serializes and deserializes all fields" {
            assertSerialization(
                PostMessageResponse(Uuid.parse("d5d19a53-d9b7-40e3-a272-64d95f95db17")),
                """
                {
                  "id": "d5d19a53-d9b7-40e3-a272-64d95f95db17"
                }
                """
            )
        }

        "PostApprecResponse serializes and deserializes all fields" {
            assertSerialization(
                PostApprecResponse(Uuid.parse("6386ac14-ffc0-4952-9a91-f607821fa66b")),
                """
                {
                  "id": "6386ac14-ffc0-4952-9a91-f607821fa66b"
                }
                """
            )
        }

        "AppRecError preserves nullable and default fields" {
            val expected = AppRecError(null, null)
            assertSerialization(
                expected,
                """
                {
                  "errorCode": null,
                  "details": null
                }
                """
            )
            Json.decodeFromString<AppRecError>(
                """
                {
                  "errorCode": null,
                  "details": null,
                  "description": null,
                  "oid": null
                }
                """
            ) shouldBe expected
        }

        "ApprecInfo preserves nullable and default fields" {
            val expected = ApprecInfo()
            assertSerialization(
                expected,
                """
                {}
                """
            )
            Json.decodeFromString<ApprecInfo>(
                """
                {
                  "appRecStatus": null,
                  "appRecErrorList": null,
                  "appRecId": null
                }
                """
            ) shouldBe expected
        }

        "AppRecTransportMetadataOverrides preserves nullable and default fields" {
            val expected = AppRecTransportMetadataOverrides()
            assertSerialization(
                expected,
                """
                {}
                """
            )
            Json.decodeFromString<AppRecTransportMetadataOverrides>(
                """
                {
                  "transportSenderHerId": null,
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
                """
            ) shouldBe expected
        }

        "MessageTransportMetadataOverrides preserves nullable and default fields" {
            val expected = MessageTransportMetadataOverrides()
            assertSerialization(
                expected,
                """
                {}
                """
            )
            Json.decodeFromString<MessageTransportMetadataOverrides>(
                """
                {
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
                """
            ) shouldBe expected
        }

        "GetMessageResponse preserves nullable and default fields" {
            val expected = GetMessageResponse(Uuid.parse("733be787-0ad0-475a-98b7-00512caa9ccb"))
            assertSerialization(
                expected,
                """
                {
                  "id": "733be787-0ad0-475a-98b7-00512caa9ccb"
                }
                """
            )
            Json.decodeFromString<GetMessageResponse>(
                """
                {
                  "id": "733be787-0ad0-475a-98b7-00512caa9ccb",
                  "senderHerId": null,
                  "receiverHerIds": null,
                  "businessDocumentId": null,
                  "businessDocumentGenDate": null,
                  "businessDocumentMsgType": null,
                  "contentType": null
                }
                """
            ) shouldBe expected
        }

        "GetStatusResponse preserves nullable and default fields" {
            val expected = GetStatusResponse()
            assertSerialization(
                expected,
                """
                {}
                """
            )
            Json.decodeFromString<GetStatusResponse>(
                """
                {
                  "statusList": null
                }
                """
            ) shouldBe expected
        }

        "MshApiProblemDetails preserves nullable and default fields" {
            val expected = MshApiProblemDetails()
            assertSerialization(
                expected,
                """
                {}
                """
            )
            Json.decodeFromString<MshApiProblemDetails>(
                """
                {
                  "type": null,
                  "title": null,
                  "status": null,
                  "detail": null,
                  "instance": null,
                  "errorCode": null,
                  "requestId": null,
                  "validationErrors": null,
                  "stackTrace": null,
                  "timestamp": null
                }
                """
            ) shouldBe expected
        }

        "MshConfiguration preserves nullable and default fields" {
            val expected = MshConfiguration(123, ReceiveNotificationChannel.API)
            assertSerialization(
                expected,
                """
                {
                  "herId": 123,
                  "receiveNotificationChannel": "Api"
                }
                """
            )
            Json.decodeFromString<MshConfiguration>(
                """
                {
                  "herId": 123,
                  "receiveNotificationChannel": "Api",
                  "clientLocked": null,
                  "rejectMessageFilters": null
                }
                """
            ) shouldBe expected
        }

        "Notification preserves nullable and default fields" {
            val expected = Notification(
                notificationId = Uuid.parse("17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"),
                type = NotificationType.NEW_MESSAGE,
                notificationReceiverHerId = 456,
                offset = 0
            )
            assertSerialization(
                expected,
                """
                {
                  "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                  "type": "NewMessage",
                  "notificationReceiverHerId": 456,
                  "offset": 0
                }
                """
            )
            Json.decodeFromString<Notification>(
                """
                {
                  "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                  "type": "NewMessage",
                  "notificationReceiverHerId": 456,
                  "offset": 0,
                  "relatedMessageId": null,
                  "notificationTriggeredByHerId": null,
                  "description": null,
                  "createdAt": null
                }
                """
            ) shouldBe expected
        }

        "UnreadNotification preserves nullable and default fields" {
            val expected = UnreadNotification(
                notificationId = Uuid.parse("17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9"),
                type = NotificationType.NEW_MESSAGE,
                notificationReceiverHerId = 456
            )
            assertSerialization(
                expected,
                """
                {
                  "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                  "type": "NewMessage",
                  "notificationReceiverHerId": 456
                }
                """
            )
            Json.decodeFromString<UnreadNotification>(
                """
                {
                  "notificationId": "17aaeaa7-fa1e-4b60-a8e9-bdc31718dfc9",
                  "type": "NewMessage",
                  "notificationReceiverHerId": 456,
                  "relatedMessageId": null,
                  "notificationTriggeredByHerId": null,
                  "description": null,
                  "createdAt": null,
                  "metadataForNewMessage": null,
                  "metadataForMessageSentStateUpdated": null,
                  "metadataForMessageDeliveryStateUpdated": null,
                  "metadataForMessageApprecInfoUpdated": null
                }
                """
            ) shouldBe expected
        }

        "PingResponse preserves nullable and default fields" {
            val expected = PingResponse("pong")
            assertSerialization(
                expected,
                """
                {
                  "response": "pong"
                }
                """
            )
            Json.decodeFromString<PingResponse>(
                """
                {
                  "response": "pong",
                  "timestampUtc": null
                }
                """
            ) shouldBe expected
        }

        "PostAppRecRequest preserves nullable and default fields" {
            val expected = PostAppRecRequest(456, AppRecStatus.OK)
            assertSerialization(
                expected,
                """
                {
                  "appRecSenderHerId": 456,
                  "appRecStatus": "Ok"
                }
                """
            )
            Json.decodeFromString<PostAppRecRequest>(
                """
                {
                  "appRecSenderHerId": 456,
                  "appRecStatus": "Ok",
                  "appRecErrorList": null,
                  "transportMetadataOverrides": null
                }
                """
            ) shouldBe expected
        }

        "PostMessageRequest preserves nullable and default fields" {
            val expected = PostMessageRequest("document", 123, listOf(456), "application/xml", "8bit", "type")
            assertSerialization(
                expected,
                """
                {
                  "businessDocument": "document",
                  "senderHerId": 123,
                  "receiverHerIds": [
                    456
                  ],
                  "contentType": "application/xml",
                  "contentTransferEncoding": "8bit",
                  "messageTypeIdentificator": "type"
                }
                """
            )
            Json.decodeFromString<PostMessageRequest>(
                """
                {
                  "businessDocument": "document",
                  "senderHerId": 123,
                  "receiverHerIds": [
                    456
                  ],
                  "contentType": "application/xml",
                  "contentTransferEncoding": "8bit",
                  "messageTypeIdentificator": "type",
                  "transportMetadataOverrides": null
                }
                """
            ) shouldBe expected
        }

        "PostMessageResponse preserves nullable and default fields" {
            val expected = PostMessageResponse()
            assertSerialization(
                expected,
                """
                {}
                """
            )
            Json.decodeFromString<PostMessageResponse>(
                """
                {
                  "id": null
                }
                """
            ) shouldBe expected
        }

        "PostApprecResponse preserves nullable and default fields" {
            val expected = PostApprecResponse()
            assertSerialization(
                expected,
                """
                {}
                """
            )
            Json.decodeFromString<PostApprecResponse>(
                """
                {
                  "id": null
                }
                """
            ) shouldBe expected
        }

        "RejectMessageFilters preserves nullable and default fields" {
            val expected = RejectMessageFilters()
            assertSerialization(
                expected,
                """
                {}
                """
            )
            Json.decodeFromString<RejectMessageFilters>(
                """
                {
                  "MessageFunction": null
                }
                """
            ) shouldBe expected
        }

        "StatusInfo preserves nullable and default fields" {
            val expected = StatusInfo(456, DeliveryState.UNCONFIRMED, false)
            assertSerialization(
                expected,
                """
                {
                  "receiverHerId": 456,
                  "transportDeliveryState": "Unconfirmed",
                  "sent": false
                }
                """
            )
            Json.decodeFromString<StatusInfo>(
                """
                {
                  "receiverHerId": 456,
                  "transportDeliveryState": "Unconfirmed",
                  "sent": false,
                  "apprecInfo": null
                }
                """
            ) shouldBe expected
        }

        "AppRecStatus uses the API values for every entry" {
            val values = mapOf(
                AppRecStatus.OK to "Ok",
                AppRecStatus.REJECTED to "Rejected",
                AppRecStatus.OK_ERROR_IN_MESSAGE_PART to "OkErrorInMessagePart"
            )
            values.keys shouldBe AppRecStatus.entries.toSet()
            values.forEach { (value, serialName) ->
                assertSerialization(value, "\"$serialName\"")
            }
        }

        "DeliveryState uses the API values for every entry" {
            val values = mapOf(
                DeliveryState.UNCONFIRMED to "Unconfirmed",
                DeliveryState.ACKNOWLEDGED to "Acknowledged",
                DeliveryState.REJECTED to "Rejected",
                DeliveryState.ABANDONED to "Abandoned"
            )
            values.keys shouldBe DeliveryState.entries.toSet()
            values.forEach { (value, serialName) ->
                assertSerialization(value, "\"$serialName\"")
            }
        }

        "NotificationType uses the API values for every entry" {
            val values = mapOf(
                NotificationType.NEW_MESSAGE to "NewMessage",
                NotificationType.REFUSED_MESSAGE to "RefusedMessage",
                NotificationType.MESSAGE_SENT_STATE_UPDATED to "MessageSentStateUpdated",
                NotificationType.MESSAGE_APPREC_INFO_UPDATED to "MessageApprecInfoUpdated",
                NotificationType.MESSAGE_DELIVERY_STATE_UPDATED to "MessageDeliveryStateUpdated"
            )
            values.keys shouldBe NotificationType.entries.toSet()
            values.forEach { (value, serialName) ->
                assertSerialization(value, "\"$serialName\"")
            }
        }

        "ReceiveNotificationChannel uses the API values for every entry" {
            val values = mapOf(
                ReceiveNotificationChannel.API to "Api"
            )
            values.keys shouldBe ReceiveNotificationChannel.entries.toSet()
            values.forEach { (value, serialName) ->
                assertSerialization(value, "\"$serialName\"")
            }
        }
    }
)

private inline fun <reified T> assertSerialization(expected: T, payload: String) {
    Json.decodeFromString<T>(payload) shouldBe expected
    Json.parseToJsonElement(Json.encodeToString(expected)) shouldBe Json.parseToJsonElement(payload)
}
