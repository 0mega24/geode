package dev.omega24.geode.data

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Reads public addresses. It blocks, so never on the main thread, and it says nothing about who plays. */
object Web {
    /** Tests and speed runs use only what is on the disk. */
    val isOff get() = System.getProperty("geode.offline") != null

    fun text(url: String) = get(url, HttpResponse.BodyHandlers.ofString())

    fun <T> get(url: String, body: HttpResponse.BodyHandler<T>, accept: String = "*/*"): T {
        if (isOff) throw IOException("the internet is off")
        val request = HttpRequest
            .newBuilder(URI(url))
            .timeout(Duration.ofSeconds(60))
            .header("User-Agent", "geode-mod")
            .header("Accept", accept)
            .build()
        val answer = HttpClient
            .newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build()
            .use { it.send(request, body) }
        if (answer.statusCode() != 200) throw IOException("$url answered ${answer.statusCode()}")
        return answer.body()
    }
}
