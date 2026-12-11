package com.dukaansaathi

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.testcontainers.postgresql.PostgreSQLContainer
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import org.mockito.Mockito
import org.springframework.test.context.bean.override.mockito.MockitoBean
import com.dukaansaathi.order.OrderStatus
import com.dukaansaathi.telegram.OrderButtons
import com.dukaansaathi.telegram.TelegramClient

@TestConfiguration(proxyBeanMethods = false)
class Containers {
    @Bean
    @ServiceConnection
    fun postgres() = PostgreSQLContainer("postgres:17-alpine")
}

private const val ADMIN = "test-admin-key"

/** Real HTTP layer, security and Postgres. Each test uses its own phone numbers. */
@SpringBootTest(properties = ["dukaan.admin-key=$ADMIN", "dukaan.telegram-bot-token="])
@AutoConfigureMockMvc
@Import(Containers::class)
class ApiTest {
    @Autowired lateinit var mvc: MockMvc
    @Autowired lateinit var json: ObjectMapper
    @Autowired lateinit var jdbc: JdbcTemplate

    // Telegram itself is never called in tests; with this stand-in, "enabled" is false unless a test turns it on.
    @MockitoBean lateinit var telegram: TelegramClient

    private class Reply(val status: Int, val body: JsonNode)

    private fun call(
        method: String,
        path: String,
        token: String? = null,
        body: Any? = null,
        adminKey: String? = null,
    ): Reply {
        val builder = request(HttpMethod.valueOf(method), path)
        token?.let { builder.header("Authorization", "Bearer $it") }
        adminKey?.let { builder.header("X-Admin-Key", it) }
        body?.let { builder.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(it)) }
        val response = mvc.perform(builder).andReturn().response
        return Reply(response.status, json.readTree(response.contentAsString.ifEmpty { "{}" }))
    }

    private fun Reply.ok(expected: Int = 200): JsonNode {
        assertEquals(expected, status, body.toString())
        return body
    }

    private var nextPhone = (System.nanoTime() % 900_000_000L) + 6_000_000_000L
    private fun phone() = (nextPhone++).toString()

    private fun shop(number: String = phone()) =
        call("POST", "/api/auth/register", body = mapOf("phone" to number, "pin" to "1111")).ok(201)["token"].asString()

    private class Seller(val phone: String, val id: Long, val token: String, val productId: Long)

    private fun seller(): Seller {
        val number = phone()
        val id = call("POST", "/api/admin/distributors", adminKey = ADMIN, body = mapOf("name" to "Test Traders", "phone" to number, "pin" to "2222"))
            .ok(201)["distributorId"].asLong()
        val token = call("POST", "/api/auth/login", body = mapOf("phone" to number, "pin" to "2222")).ok()["token"].asString()
        val product = call("POST", "/api/distributor/products", token, mapOf("code" to "marie", "name" to "Marie", "size" to "35 g"))
            .ok(201)["id"].asLong()
        return Seller(number, id, token, product)
    }

    private fun joinPin(seller: Seller) = call("GET", "/api/distributor/join-pin", seller.token).ok()["pin"].asString()

    private fun wrong(pin: String) = if (pin == "0000") "1111" else "0000"

    private fun join(shop: String, distributorId: Long, pin: String) =
        call("POST", "/api/distributors/$distributorId/join", shop, mapOf("pin" to pin))

    private fun approved(seller: Seller): String {
        val shop = shop()
        join(shop, seller.id, joinPin(seller)).ok()
        return shop
    }

    private fun orderBody(seller: Seller, peti: Int = 1, bundle: Int = 3, requestId: UUID = UUID.randomUUID()) = mapOf(
        "distributorId" to seller.id,
        "requestId" to requestId,
        "items" to listOf(mapOf("productId" to seller.productId, "peti" to peti, "bundle" to bundle)),
    )

    @Test
    fun `order flows from shop to distributor and gets delivered`() {
        val seller = seller()
        val shop = approved(seller)

        val placed = call("POST", "/api/orders", shop, orderBody(seller)).ok(201)
        // 1 peti + 3 bundles = 15 bundles x 12 packets
        assertEquals(180, placed["order"]["pcs"].asInt())
        assertEquals("marie", placed["items"][0]["code"].asString())
        assertEquals(180, placed["items"][0]["pcs"].asInt())
        assertEquals(1001, placed["order"]["number"].asInt())

        val id = placed["order"]["id"].asLong()
        assertEquals(1, call("GET", "/api/distributor/orders?status=PLACED", seller.token).ok().size())
        for (status in listOf("CONFIRMED", "ON_THE_WAY", "DELIVERED")) {
            call("POST", "/api/distributor/orders/$id/status", seller.token, mapOf("status" to status)).ok()
        }
        val seen = call("GET", "/api/orders/$id", shop).ok()
        assertEquals("DELIVERED", seen["order"]["status"].asString())
        assertEquals(4, seen["history"].size())
        call("POST", "/api/distributor/orders/$id/status", seller.token, mapOf("status" to "REJECTED")).ok(409)
    }

    @Test
    fun `sending the same order twice creates one order`() {
        val seller = seller()
        val shop = approved(seller)
        val body = orderBody(seller)

        val first = call("POST", "/api/orders", shop, body).ok(201)
        val second = call("POST", "/api/orders", shop, body).ok(201)

        assertEquals(first["order"]["id"], second["order"]["id"])
        assertEquals(1, call("GET", "/api/orders", shop).ok().size())
    }

    @Test
    fun `a shop cannot see products or order before adding the distributor`() {
        val seller = seller()
        val shop = shop()

        call("GET", "/api/distributors/${seller.id}/products", shop).ok(403)
        call("POST", "/api/orders", shop, orderBody(seller)).ok(403)
    }

    @Test
    fun `nobody can read another account's orders`() {
        val seller = seller()
        val shop = approved(seller)
        val id = call("POST", "/api/orders", shop, orderBody(seller)).ok(201)["order"]["id"].asLong()
        val other = seller()

        call("GET", "/api/orders/$id", approved(other)).ok(404)
        call("GET", "/api/distributor/orders/$id", other.token).ok(404)
        call("GET", "/api/distributor/orders", shop).ok(403)
        call("GET", "/api/orders").ok(401)
    }

    @Test
    fun `five wrong PINs lock the number even for the right PIN`() {
        val number = phone()
        shop(number)
        val wrong = mapOf("phone" to number, "pin" to "0000")

        repeat(5) { call("POST", "/api/auth/login", body = wrong).ok(401) }

        call("POST", "/api/auth/login", body = mapOf("phone" to number, "pin" to "1111")).ok(429)
    }

    @Test
    fun `logging out ends the session`() {
        val token = shop()
        call("GET", "/api/me", token).ok()
        call("POST", "/api/auth/logout", token).ok(204)
        call("GET", "/api/me", token).ok(401)
    }

    @Test
    fun `deleting an account frees the number and cancels open orders`() {
        val seller = seller()
        val shop = approved(seller)
        val number = call("GET", "/api/me", shop).ok()["phone"].asString()
        val id = call("POST", "/api/orders", shop, orderBody(seller)).ok(201)["order"]["id"].asLong()

        call("DELETE", "/api/me", shop, mapOf("pin" to "9999")).ok(401)
        call("DELETE", "/api/me", shop, mapOf("pin" to "1111")).ok(204)

        call("GET", "/api/me", shop).ok(401)
        val kept = call("GET", "/api/distributor/orders/$id", seller.token).ok()["order"]
        assertEquals("CANCELLED", kept["status"].asString())
        assertEquals(true, kept["shopPhone"].isNull)
        shop(number)
    }

    @Test
    fun `bad quantities and bad bodies are refused`() {
        val seller = seller()
        val shop = approved(seller)

        call("POST", "/api/orders", shop, orderBody(seller, peti = -1, bundle = 3)).ok(400)
        call("POST", "/api/orders", shop, orderBody(seller, peti = 0, bundle = 0)).ok(400)
        call("POST", "/api/orders", shop, orderBody(seller, peti = 501)).ok(400)
        assertEquals("invalid_request", call("POST", "/api/orders", shop, mapOf("nope" to 1)).ok(400)["code"].asString())
        assertEquals(0, call("GET", "/api/orders", shop).ok().size())
    }

    @Test
    fun `a distributor added straight into the database can be found and joined`() {
        val name = "Handmade${System.nanoTime()}"
        val number = phone()
        jdbc.update("insert into distributors (name, phone) values (?, ?)", name, number)
        val row = jdbc.queryForMap("select id, join_pin from distributors where phone = ?", number)
        val id = row["id"] as Long
        val pin = row["join_pin"] as String
        jdbc.update("insert into products (distributor_id, name, pack_size) values (?, 'Rusk', '50 g')", id)
        val shop = shop()

        val found = call("GET", "/api/distributors/search?name=${name.lowercase()}", shop).ok()
        assertEquals(id, found[0]["id"].asLong())
        assertEquals(false, found[0]["added"].asBoolean())

        join(shop, id, wrong(pin)).ok(403)
        join(shop, id, pin).ok()
        assertEquals("Rusk", call("GET", "/api/distributors/$id/products", shop).ok()[0]["name"].asString())
        call("POST", "/api/auth/register", body = mapOf("phone" to number, "pin" to "1111")).ok(409)
    }

    @Test
    fun `five wrong join PINs lock joining`() {
        val seller = seller()
        val pin = joinPin(seller)
        val shop = shop()

        repeat(5) { join(shop, seller.id, wrong(pin)).ok(403) }

        join(shop, seller.id, pin).ok(429)
    }

    @Test
    fun `a rejected shop cannot join again with the PIN`() {
        val seller = seller()
        val shop = approved(seller)
        val shopId = call("GET", "/api/distributor/shops", seller.token).ok()[0]["shopId"].asLong()

        call("POST", "/api/distributor/shops/$shopId/reject", seller.token).ok(204)

        join(shop, seller.id, joinPin(seller)).ok(403)
        call("GET", "/api/distributors/${seller.id}/products", shop).ok(403)
    }

    @Test
    fun `an empty search lists every distributor and a name narrows it`() {
        val seller = seller()
        val shop = shop()
        val all = call("GET", "/api/distributors/search", shop).ok()
        assertEquals(true, (0 until all.size()).any { all[it]["id"].asLong() == seller.id })
        val few = call("GET", "/api/distributors/search?name=zzzz-nobody", shop).ok()
        assertEquals(0, few.size())
    }

    @Test
    fun `a PIN must be exactly 4 digits`() {
        for (pin in listOf("123", "12345", "12ab")) {
            call("POST", "/api/auth/register", body = mapOf("phone" to phone(), "pin" to pin)).ok(400)
        }
    }

    private fun resetCode(seller: Seller, shopId: Long) =
        call("POST", "/api/distributor/shops/$shopId/reset-code", seller.token).ok()["code"].asString()

    private fun shopId(seller: Seller) = call("GET", "/api/distributor/shops", seller.token).ok()[0]["shopId"].asLong()

    private fun reset(number: String, code: String, pin: String) =
        call("POST", "/api/auth/reset-pin", body = mapOf("phone" to number, "code" to code, "pin" to pin))

    @Test
    fun `a distributor's code lets a shop that forgot its PIN choose a new one`() {
        val seller = seller()
        val number = phone()
        val old = shop(number)
        join(old, seller.id, joinPin(seller)).ok()
        val code = resetCode(seller, shopId(seller))

        val fresh = reset(number, code, "4321").ok()["token"].asString()

        call("POST", "/api/auth/login", body = mapOf("phone" to number, "pin" to "1111")).ok(401)
        call("POST", "/api/auth/login", body = mapOf("phone" to number, "pin" to "4321")).ok()
        call("GET", "/api/me", fresh).ok()
        call("GET", "/api/me", old).ok(401) // the old phone is logged out
        reset(number, code, "5555").ok(403) // a code works once
    }

    @Test
    fun `reset codes are limited, expire and need the right distributor`() {
        val seller = seller()
        val number = phone()
        shop(number)
        val stranger = seller()
        val strangerShop = approved(stranger)
        val strangerId = call("GET", "/api/distributor/shops", stranger.token).ok()[0]["shopId"].asLong()

        // A distributor cannot issue a code for a shop that never added it.
        call("POST", "/api/distributor/shops/$strangerId/reset-code", seller.token).ok(404)
        call("POST", "/api/distributor/shops/$strangerId/reset-code", strangerShop).ok(403)

        join(call("POST", "/api/auth/login", body = mapOf("phone" to number, "pin" to "1111")).ok()["token"].asString(), seller.id, joinPin(seller)).ok()
        val code = resetCode(seller, shopId(seller))
        val wrongCode = if (code == "000000") "111111" else "000000"
        repeat(5) { reset(number, wrongCode, "4321").ok(403) }
        reset(number, code, "4321").ok(403) // five misses cancel the code

        val again = resetCode(seller, shopId(seller))
        jdbc.update("update users set reset_expires_at = now() - interval '1 minute' where phone = ?", number)
        reset(number, again, "4321").ok(403) // expired
        reset(phone(), again, "4321").ok(403) // unknown number gets the same answer
        call("POST", "/api/auth/reset-pin", body = mapOf("phone" to number, "code" to "12", "pin" to "4321")).ok(400)
    }

    @Test
    fun `a new shop gets the default distributor without a PIN`() {
        val seller = seller()
        jdbc.update("update distributors set auto_add = true where id = ?", seller.id)
        try {
            val shop = shop()
            val mine = call("GET", "/api/distributors", shop).ok()
            assertEquals(seller.id, mine[0]["id"].asLong())
            assertEquals("ACTIVE", mine[0]["status"].asString())
            call("GET", "/api/distributors/${seller.id}/products", shop).ok()
        } finally {
            jdbc.update("update distributors set auto_add = false where id = ?", seller.id)
        }
    }

    @Test
    fun `the privacy and deletion pages are public`() {
        for (path in listOf("/privacy", "/delete-account")) {
            val response = mvc.perform(request(HttpMethod.GET, path)).andReturn().response
            assertEquals(200, response.status)
            assertEquals(true, response.contentAsString.contains("Dukaan Saathi"))
            assertEquals(true, response.contentAsString.contains("mailto:"))
        }
    }

    @Test
    fun `the health check is open and needs no login`() {
        assertEquals("ok", call("GET", "/api/health").ok()["status"].asString())
    }

    @Test
    fun `onboarding needs the admin key`() {
        val body = mapOf("name" to "Fake", "phone" to phone(), "pin" to "2222")
        call("POST", "/api/admin/distributors", body = body).ok(403)
        call("POST", "/api/admin/distributors", adminKey = "guess", body = body).ok(403)
    }

    @Test
    fun `the admin key signs in as a distributor, and nobody else can`() {
        val seller = seller()
        call("POST", "/api/admin/distributors/${seller.phone}/session").ok(403)
        call("POST", "/api/admin/distributors/${seller.phone}/session", adminKey = "guess").ok(403)
        val token = call("POST", "/api/admin/distributors/${seller.phone}/session", adminKey = ADMIN).ok()["token"].asString()
        call("GET", "/api/distributor/join-pin", token).ok()
        // A shop's number is not a distributor.
        call("POST", "/api/admin/distributors/${phone().also { shop(it) }}/session", adminKey = ADMIN).ok(404)
    }

    @Test
    fun `orders still work when Telegram is off, and linking says it is off`() {
        val seller = seller()
        // The test server has no bot token. A chat on file is simply ignored.
        jdbc.update("update distributors set telegram_chat_id = 42 where id = ?", seller.id)
        call("POST", "/api/distributor/telegram/link", seller.token).ok(503)
        call("POST", "/api/distributor/telegram/check", seller.token).ok(503)
        call("POST", "/api/orders", approved(seller), orderBody(seller)).ok(201)
    }

    private fun webhook(update: Map<String, Any>, secret: String? = "s3cret"): Int {
        val builder = request(HttpMethod.POST, "/api/telegram/webhook").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(update))
        secret?.let { builder.header("X-Telegram-Bot-Api-Secret-Token", it) }
        return mvc.perform(builder).andReturn().response.status
    }

    private fun tap(chat: Long, data: String, text: String = "New order #1001\n\nStatus: Placed") = mapOf(
        "callback_query" to mapOf(
            "id" to "cb1",
            "data" to data,
            "message" to mapOf("message_id" to 7, "text" to text, "chat" to mapOf("id" to chat)),
        ),
    )

    private var nextChat = 1_000_000L + System.nanoTime() % 1_000_000
    private fun chat() = nextChat++

    private fun telegramOn() {
        Mockito.`when`(telegram.enabled).thenReturn(true)
        Mockito.`when`(telegram.webhookSecret).thenReturn("s3cret")
    }

    @Test
    fun `a distributor moves an order by tapping buttons in Telegram`() {
        telegramOn()
        val chat = chat()
        val seller = seller()
        val shop = approved(seller)
        val id = call("POST", "/api/orders", shop, orderBody(seller)).ok(201)["order"]["id"].asLong()
        jdbc.update("update distributors set telegram_chat_id = $chat where id = ?", seller.id)

        assertEquals(200, webhook(tap(chat, "o:$id:CONFIRMED")))
        assertEquals("CONFIRMED", call("GET", "/api/orders/$id", shop).ok()["order"]["status"].asString())
        Mockito.verify(telegram).edit(chat, 7, "New order #1001\n\nStatus: Confirmed", OrderButtons.after(id, OrderStatus.CONFIRMED))
        Mockito.verify(telegram).answer("cb1", "Marked confirmed")

        // A button for a step that is no longer allowed changes nothing.
        Mockito.clearInvocations(telegram)
        assertEquals(200, webhook(tap(chat, "o:$id:PLACED")))
        assertEquals("CONFIRMED", call("GET", "/api/orders/$id", shop).ok()["order"]["status"].asString())
        Mockito.verify(telegram).answer("cb1", "This order cannot move to that step now")
    }

    @Test
    fun `telegram buttons only work from the linked chat and with the right secret`() {
        telegramOn()
        val chat = chat()
        val otherChat = chat()
        val seller = seller()
        val other = seller()
        val shop = approved(seller)
        val id = call("POST", "/api/orders", shop, orderBody(seller)).ok(201)["order"]["id"].asLong()
        jdbc.update("update distributors set telegram_chat_id = $chat where id = ?", seller.id)
        jdbc.update("update distributors set telegram_chat_id = $otherChat where id = ?", other.id)

        // Another distributor's chat cannot touch this order, and an unknown chat cannot either.
        assertEquals(200, webhook(tap(otherChat, "o:$id:CONFIRMED")))
        assertEquals(200, webhook(tap(chat() + 5000, "o:$id:CONFIRMED")))
        assertEquals("PLACED", call("GET", "/api/orders/$id", shop).ok()["order"]["status"].asString())
        // Not from Telegram: refused outright.
        assertEquals(403, webhook(tap(chat, "o:$id:CONFIRMED"), secret = null))
        assertEquals(403, webhook(tap(chat, "o:$id:CONFIRMED"), secret = "guess"))
        assertEquals("PLACED", call("GET", "/api/orders/$id", shop).ok()["order"]["status"].asString())
    }

    @Test
    fun `pressing Start with the link code connects the chat`() {
        telegramOn()
        val chat = chat()
        val seller = seller()
        jdbc.update("update distributors set telegram_link_code = 'abc123' where id = ?", seller.id)
        assertEquals(200, webhook(mapOf("message" to mapOf("text" to "/start abc123", "chat" to mapOf("id" to chat)))))
        assertEquals(chat, jdbc.queryForObject("select telegram_chat_id from distributors where id = ?", Long::class.java, seller.id))
        assertEquals(null, jdbc.queryForObject("select telegram_link_code from distributors where id = ?", String::class.java, seller.id))
    }
}
