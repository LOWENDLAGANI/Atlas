package com.atlas.stream

import android.app.Application
import android.content.Context
import com.atlas.stream.data.local.AtlasDatabase
import com.atlas.stream.data.remote.CatalogApi
import com.atlas.stream.data.repository.CatalogRepository
import com.atlas.stream.data.repository.LibraryRepository

class AtlasApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Small manual DI graph: one database, one catalog repository, one library repository. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val database: AtlasDatabase by lazy { AtlasDatabase.create(appContext) }

    val catalogRepository: CatalogRepository by lazy {
        CatalogRepository(
            api = CatalogApi.create(),
            assets = appContext.assets,
            endpoint = BuildConfig.CATALOG_ENDPOINT,
        )
    }

    val libraryRepository: LibraryRepository by lazy { LibraryRepository(database) }
}
