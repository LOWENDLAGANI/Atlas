package com.atlas.stream

import android.app.Application
import android.content.Context
import com.atlas.stream.data.auth.AuthApi
import com.atlas.stream.data.auth.AuthRepository
import com.atlas.stream.data.auth.SessionStore
import com.atlas.stream.data.remote.AdminApi
import com.atlas.stream.data.remote.AdminClient
import com.atlas.stream.data.remote.CatalogApi
import com.atlas.stream.data.remote.LibraryApi
import com.atlas.stream.data.repository.CatalogRepository
import com.atlas.stream.data.repository.DownloadRepository
import com.atlas.stream.data.repository.LibraryRepository
import com.atlas.stream.data.repository.LocalMediaRepository
import com.atlas.stream.data.repository.ProfileRepository
import com.atlas.stream.data.update.UpdateApi
import com.atlas.stream.data.update.UpdateRepository
import com.atlas.stream.data.youtube.YouTubeAuthRepository
import com.atlas.stream.data.youtube.YouTubeRepository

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

    /** Supabase project URL, derived from the catalog function URL. */
    private val supabaseUrl: String by lazy {
        val catalog = BuildConfig.CATALOG_ENDPOINT
        val base = catalog.substringBefore("/functions/v1/")
        if (base.startsWith("http") && base != catalog) base.trimEnd('/') else ""
    }

    val catalogRepository: CatalogRepository by lazy {
        CatalogRepository(
            api = CatalogApi.create(),
            endpoint = BuildConfig.CATALOG_ENDPOINT,
        )
    }

    val authRepository: AuthRepository by lazy {
        AuthRepository(
            api = AuthApi.create(supabaseUrl),
            store = SessionStore(appContext),
            supabaseUrl = supabaseUrl,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
        )
    }

    private val libraryApi: LibraryApi by lazy {
        LibraryApi.create(supabaseUrl, BuildConfig.SUPABASE_ANON_KEY)
    }

    val profileRepository: ProfileRepository by lazy {
        ProfileRepository(
            context = appContext,
            api = libraryApi,
            authRepository = authRepository,
        )
    }

    val libraryRepository: LibraryRepository by lazy {
        LibraryRepository(
            api = libraryApi,
            authRepository = authRepository,
            profileRepository = profileRepository,
        )
    }

    val downloadRepository: DownloadRepository by lazy {
        DownloadRepository(appContext)
    }

    val localMediaRepository: LocalMediaRepository by lazy {
        LocalMediaRepository(appContext)
    }

    val youTubeRepository: YouTubeRepository by lazy {
        YouTubeRepository()
    }

    val youTubeAuthRepository: YouTubeAuthRepository by lazy {
        YouTubeAuthRepository(appContext)
    }

    /** The admin function lives next to the catalog function on the same Supabase project. */
    private val adminEndpoint: String by lazy {
        if (supabaseUrl.isBlank()) "" else "$supabaseUrl/functions/v1/admin"
    }

    val adminClient: AdminClient by lazy { AdminClient(AdminApi.create(), adminEndpoint) }

    /** Interactive bulk upload web page, served by the `web` edge function. */
    val webAdminUrl: String by lazy {
        if (supabaseUrl.isBlank()) "" else "$supabaseUrl/functions/v1/web"
    }

    val updateRepository: UpdateRepository by lazy {
        UpdateRepository(
            api = UpdateApi.create(supabaseUrl),
            supabaseUrl = supabaseUrl,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
        )
    }
}
