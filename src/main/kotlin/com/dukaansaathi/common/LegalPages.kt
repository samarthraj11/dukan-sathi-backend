package com.dukaansaathi.common

import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.util.HtmlUtils

/**
 * The public pages the Play Store asks for. They need no login. The contact email is set with
 * CONTACT_EMAIL, so it is never written into the code.
 */
@RestController
class LegalPages(@Value("\${dukaan.contact-email:}") private val contactEmail: String) {
    @GetMapping("/privacy")
    fun privacy() = page("Privacy policy", PRIVACY + contact())

    @GetMapping("/delete-account")
    fun deleteAccount() = page("Delete your account", DELETE + contact())

    private fun contact(): String {
        if (contactEmail.isBlank()) return ""
        val email = HtmlUtils.htmlEscape(contactEmail)
        return "<h2>Contact</h2><p>Write to <a href=\"mailto:$email\">$email</a>.</p>"
    }

    private fun page(title: String, body: String): ResponseEntity<String> {
        val html = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>$title - Dukaan Saathi</title>
<style>body{font:18px/1.6 system-ui,sans-serif;max-width:40rem;margin:2rem auto;padding:0 1rem;color:#222}
h1{font-size:1.9rem}h2{font-size:1.3rem;margin-top:2rem}a{color:#4a52a8}</style></head>
<body><h1>$title</h1>$body<p><small>Dukaan Saathi. Last updated 9 December 2026.</small></p></body></html>"""
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(html)
    }

    private companion object {
        const val PRIVACY = """
<p>Dukaan Saathi is an app for shopkeepers to order biscuits and similar goods from their distributors in peti
and bundles. This page says what the app keeps about you and why.</p>

<h2>What we keep</h2>
<ul>
<li><b>Your mobile number</b>, to log you in and to tell a distributor which shop an order is from.</li>
<li><b>Your PIN.</b> We keep only a scrambled form of it, so nobody, including us, can read it back.</li>
<li><b>Your shop name</b>, if you typed one.</li>
<li><b>Your orders:</b> what you ordered, how many, which distributor, and the times it was placed and updated.</li>
<li><b>Which distributors you have added.</b></li>
</ul>
<p>We do not collect your location, contacts, photos or messages. We show no ads and use no tracking or
analytics. When you pick your number from Google's list at login, Google shows it on your phone and the app
receives only the number you choose.</p>

<h2>Who can see it</h2>
<ul>
<li><b>The distributor you order from</b> sees your shop name, mobile number and your orders. We also send
each new order, with the shop name and number, to that distributor's Telegram chat.</li>
<li><b>Services that run the app for us:</b> Supabase (our database), Render (our server) and Telegram (order
alerts). They handle data only to run the app.</li>
</ul>
<p>We do not sell your data and do not share it with anyone else.</p>

<h2>How long we keep it</h2>
<p>Until you delete your account. After that, your number, name, PIN and the list of your distributors are
removed. Orders you already placed stay in the distributor's own records without your number or name, and any
order still open is cancelled.</p>

<h2>Your choices</h2>
<p>You can delete your account in the app at any time (see the page on deleting your account at
<a href="/delete-account">/delete-account</a>). You can also ask us to correct or delete your data.</p>
"""
        const val DELETE = """
<h2>In the app</h2>
<ol>
<li>Open the app and log in.</li>
<li>Tap <b>Account</b> at the bottom.</li>
<li>Tap <b>Delete account</b>.</li>
<li>Type your PIN to confirm.</li>
</ol>
<p>This cannot be undone.</p>

<h2>What is deleted</h2>
<ul>
<li>Your mobile number, shop name and PIN.</li>
<li>Your logins on every phone, and the list of distributors you added.</li>
<li>Any order that is still open is cancelled.</li>
</ul>
<p>Orders you already placed stay in your distributor's own records, with no number or name attached to them.</p>

<h2>If you cannot log in</h2>
<p>If you have forgotten your PIN, ask your distributor for a reset code in the app first, then delete your
account. If that does not work, contact us below with your registered mobile number, and we will delete the
account for you.</p>
"""
    }
}
