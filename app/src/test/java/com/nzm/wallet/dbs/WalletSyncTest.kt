package com.nzm.wallet.dbs

import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.lang.reflect.Proxy

class WalletSyncTest {
    @Test
    fun unreadableFolderKeepsTheWalletList() {
        val untouched = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WalletDao::class.java)) { _, m, _ ->
            throw AssertionError("${m.name} was called")
        } as WalletDao
        runBlocking { untouched.syncWithVault(emptyList()) }
    }
}
