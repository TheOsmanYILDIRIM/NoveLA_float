package my.noveldokusha.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import my.noveldokusha.App
import my.noveldokusha.AppNavigationRoutes
import my.noveldokusha.BuildConfig
import my.noveldokusha.ExtensionRepository
import my.noveldokusha.core.AppInternalState
import my.noveldokusha.core.ExtensionManager
import my.noveldokusha.core.Toasty
import my.noveldokusha.core.ToastyToast
import my.noveldokusha.core.OfflineVideoCleaner
import my.noveldokusha.core.appPreferences.TranslationSettingsResolver
import my.noveldokusha.data.TranslationSettingsResolverImpl
import my.noveldokusha.feature.local_database.AppDatabase
import my.noveldokusha.navigation.NavigationRoutes
import javax.inject.Singleton

@InstallIn(SingletonComponent::class)
@Module
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindAppNavigationRoutes(nav: AppNavigationRoutes): NavigationRoutes

    @Binds
    @Singleton
    abstract fun bindToasty(toast: ToastyToast): Toasty

    @Binds
    @Singleton
    abstract fun bindExtensionManager(extensionRepository: ExtensionRepository): ExtensionManager

    @Binds
    @Singleton
    abstract fun bindTranslationSettingsResolver(
        impl: TranslationSettingsResolverImpl
    ): TranslationSettingsResolver

    companion object {
        // Legacy files are never deleted during upgrade. Only the existing explicit
        // "clear offline video" settings action may remove this old private directory.
        @Provides
        @Singleton
        fun provideOfflineVideoCleaner(@ApplicationContext context: Context): OfflineVideoCleaner =
            object : OfflineVideoCleaner {
                override fun removeAll() {
                    val directory = java.io.File(context.filesDir, "video_downloads")
                    check(!directory.exists() || directory.deleteRecursively())
                }
            }


        @Provides
        @Singleton
        fun providesApp(@ApplicationContext context: Context): App {
            return context as App
        }

        @Provides
        @Singleton
        fun providesAppInternalState(): AppInternalState = object : AppInternalState {
            override val isDebugMode = BuildConfig.DEBUG
            override val versionCode = BuildConfig.VERSION_CODE
            override val versionName = BuildConfig.VERSION_NAME
            override val gitCommitHash = BuildConfig.GIT_COMMIT_HASH
        }



    }
}
