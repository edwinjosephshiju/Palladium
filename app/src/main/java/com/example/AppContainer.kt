package com.example

import android.content.Context
import com.example.data.adblock.UbolFilterEngine
import com.example.data.adblock.UbolRulesetUpdater
import com.example.data.cache.FaviconFetcher
import com.example.data.cache.PageCacheManager
import com.example.data.prefs.AccountStore
import com.example.data.prefs.AppPreferences
import com.example.data.prefs.WebAppStore
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val preferences = AppPreferences(context)
    val webAppStore = WebAppStore(context)
    val accountStore = AccountStore(context, okHttpClient)
    val faviconFetcher = FaviconFetcher(context, okHttpClient)
    val filterEngine = UbolFilterEngine(context)
    val rulesetUpdater = UbolRulesetUpdater(
        context = context,
        okHttpClient = okHttpClient,
        filterEngine = filterEngine,
        preferences = preferences
    )
    val pageCacheManager = PageCacheManager(
        context = context,
        okHttpClient = okHttpClient
    )
}
