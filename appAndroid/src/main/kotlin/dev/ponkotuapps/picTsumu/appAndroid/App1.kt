package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.buildFailureDatabase
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.stats.installUncaughtHandler
import dev.ponkotuapps.picTsumu.common.stats.postHogModule
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidApplication
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.dsl.module

class App1 : Application() {
    internal val foregroundComponents by lazy {
        ForegroundComponents(CoroutineScope(SupervisorJob() + dispatcherProvider.default))
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    foregroundComponents.add(activity)
                }

                override fun onActivityStopped(activity: Activity) {
                    foregroundComponents.remove(activity)
                }

                override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) {
                    foregroundComponents.remove(activity)
                }
            },
        )
        val telemetryDirectory = filesDir.resolve("telemetry")
        val app = startKoin {
            androidLogger()
            androidContext(this@App1)
            modules(
                module {
                    single { PicTsumuUiState(preferences = get()) }
                    single<FailureDatabase> {
                        val path = androidApplication().getDatabasePath("failures.db").absolutePath
                        buildFailureDatabase(
                            Room.databaseBuilder<FailureDatabase>(androidApplication(), path),
                            dispatchers = get(),
                        )
                    }
                    single<LogTag.Printer> { AndroidLogPrinter() }
                    single<DispatcherProvider> { AndroidDispatcherProvider() }
                    single<PrefStoreFactory> {
                        AndroidPrefStoreFactory(androidApplication())
                    }
                    single {
                        AppPref(get<PrefStoreFactory>().prefStore(AppPref.STORE_NAME))
                    }
                },
                postHogModule(
                    directory = telemetryDirectory,
                    database = {
                        telemetryDirectory.mkdirs()
                        buildTelemetryDatabase(
                            Room.databaseBuilder<TelemetryDatabase>(
                                this@App1,
                                telemetryDirectory.resolve("events.db").absolutePath,
                            ),
                        )
                    },
                    optOut = { !appPref.sendUsageStatistics.value },
                    senderFactory = { PostHogSenderAndroid(foregroundComponents) },
                ),
            )
        }
        runCatching { app.koin.get<Telemetry>() }
        installUncaughtHandler()
    }
}
