package com.nzm.wallet.chain

import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import java.net.InetSocketAddress

/** A local JSON-RPC node. [answer] gives the HTTP status and body for the n-th call (from 0) of a method. */
class FakeRpc(private val answer: (method: String, n: Int) -> Pair<Int, String>) : AutoCloseable {
    private val calls = HashMap<String, Int>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            val method = JSONObject(x.requestBody.reader().readText()).getString("method")
            val n = calls.merge(method, 1, Int::plus)!! - 1
            val (code, body) = answer(method, n)
            val bytes = body.toByteArray()
            x.responseHeaders.add("Content-Type", "application/json")
            x.sendResponseHeaders(code, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            x.responseBody.use { it.write(bytes) }
        }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"

    override fun close() = server.stop(0)

    companion object {
        fun ok(result: String) = 200 to """{"jsonrpc":"2.0","id":1,"result":$result}"""
        fun error(message: String, http: Int = 200) =
            http to """{"jsonrpc":"2.0","id":1,"error":{"code":-32000,"message":"$message"}}"""
    }
}
