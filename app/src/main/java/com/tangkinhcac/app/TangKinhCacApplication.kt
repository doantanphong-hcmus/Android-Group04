package com.tangkinhcac.app

import android.app.Application
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import com.google.gson.Gson
import com.tangkinhcac.app.data.local.LocalProgressRepository
import com.tangkinhcac.app.data.local.LocalReadingNoteRepository
import com.tangkinhcac.app.data.local.TangKinhCacDatabase
import com.tangkinhcac.app.data.local.auth.AuthTokenStore
import com.tangkinhcac.app.data.local.auth.KeystoreAuthTokenStore
import com.tangkinhcac.app.data.remote.article.RetrofitArticleGateway
import com.tangkinhcac.app.data.remote.auth.AuthApi
import com.tangkinhcac.app.data.remote.auth.AuthRequestInterceptor
import com.tangkinhcac.app.data.remote.auth.RetrofitAuthGateway
import com.tangkinhcac.app.data.remote.auth.RetrofitProfileImageGateway
import com.tangkinhcac.app.data.remote.community.RetrofitCommunityGateway
import com.tangkinhcac.app.data.remote.isbn.RetrofitIsbnLookupGateway
import com.tangkinhcac.app.data.remote.payment.RetrofitPaymentGateway
import com.tangkinhcac.app.data.repository.ArticleRepository
import com.tangkinhcac.app.data.repository.AudiobookRepository
import com.tangkinhcac.app.data.repository.AuthRepository
import com.tangkinhcac.app.data.repository.BackendArticleRepository
import com.tangkinhcac.app.data.repository.BackendAuthRepository
import com.tangkinhcac.app.data.repository.BackendCommunityRepository
import com.tangkinhcac.app.data.repository.BookReaderRepository
import com.tangkinhcac.app.data.repository.CommunityRepository
import com.tangkinhcac.app.data.repository.IsbnLookupRepository
import com.tangkinhcac.app.data.repository.PaymentRepository
import com.tangkinhcac.app.data.repository.ProfileImageRepository
import com.tangkinhcac.app.data.repository.ProgressRepository
import com.tangkinhcac.app.data.repository.ReadingNoteRepository
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class TangKinhCacApplication : Application() {
    // Storage services stay lazy so application startup does not open resources before a repository needs them.
    internal val localDatabase: TangKinhCacDatabase by lazy {
        TangKinhCacDatabase.create(applicationContext)
    }

    private val authTokenStore: AuthTokenStore by lazy {
        KeystoreAuthTokenStore(applicationContext)
    }

    private val gson: Gson by lazy { Gson() }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .addInterceptor(
                AuthRequestInterceptor(authTokenStore) { AppCompatDelegate.getApplicationLocales()[0]?.language },
            ).build()
    }

    private val retrofit: Retrofit by lazy {
        Retrofit
            .Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(httpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    private val authApi: AuthApi by lazy { retrofit.create(AuthApi::class.java) }

    val bookReaderRepository: BookReaderRepository by lazy {
        BookReaderRepository(applicationContext, retrofit, OkHttpClient())
    }

    val audiobookRepository: AudiobookRepository by lazy { AudiobookRepository(retrofit) }

    val progressRepository: ProgressRepository by lazy {
        LocalProgressRepository(localDatabase.bookProgressDao(), authTokenStore, authRepository)
    }

    val articleRepository: ArticleRepository by lazy {
        BackendArticleRepository(
            applicationContext,
            RetrofitArticleGateway(retrofit, authTokenStore, gson),
            communityRepository,
        ) { authTokenStore.accountId }
    }

    val readingNoteRepository: ReadingNoteRepository by lazy {
        LocalReadingNoteRepository(localDatabase.readingNoteDao(), authTokenStore, progressRepository::accountId)
    }

    val profileImageRepository: ProfileImageRepository by lazy {
        val uploadClient =
            httpClient
                .newBuilder()
                .retryOnConnectionFailure(false)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        RetrofitProfileImageGateway(retrofit.newBuilder().client(uploadClient).build(), authTokenStore)
    }

    val isbnLookupRepository: IsbnLookupRepository by lazy {
        val lookupClient =
            httpClient
                .newBuilder()
                .callTimeout(65, TimeUnit.SECONDS)
                .readTimeout(65, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        RetrofitIsbnLookupGateway(retrofit.newBuilder().client(lookupClient).build(), authTokenStore)
    }

    val paymentRepository: PaymentRepository by lazy {
        RetrofitPaymentGateway(
            retrofit.newBuilder().client(httpClient.newBuilder().retryOnConnectionFailure(false).build()).build(),
            authTokenStore,
            gson,
        )
    }

    val communityRepository: CommunityRepository by lazy {
        BackendCommunityRepository(RetrofitCommunityGateway(retrofit, httpClient, authTokenStore, gson))
    }

    // A single repository owns token lifecycle and keeps HTTP details outside the UI layer.
    val authRepository: AuthRepository by lazy {
        BackendAuthRepository(
            gateway = RetrofitAuthGateway(authApi, gson),
            tokenStore = authTokenStore,
            deviceName = deviceName(),
        )
    }

    private fun deviceName(): String {
        // The API requires a stable human-readable label no longer than 100 characters.
        return "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "Android" }.take(100)
    }
}
