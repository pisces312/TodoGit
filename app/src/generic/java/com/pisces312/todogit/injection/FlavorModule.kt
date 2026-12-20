package com.pisces312.todogit.injection

import com.google.android.material.color.DynamicColors
import com.todoroo.andlib.utility.AndroidUtilities
import com.pisces312.todogit.AppStore
import com.pisces312.todogit.PlatformConfiguration
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.pisces312.todogit.location.Geocoder
import com.pisces312.todogit.location.GeocoderNominatim
import com.pisces312.todogit.location.LocationService
import com.pisces312.todogit.location.LocationServiceAndroid
import com.pisces312.todogit.location.MapFragment
import com.pisces312.todogit.location.OsmMapFragment

import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
class FlavorModule {
    @Provides
    @Singleton
    fun providePlayBilling(
        billing: com.pisces312.todogit.billing.NoOpPlayBilling,
    ): com.pisces312.todogit.billing.PlayBilling = billing

    @Provides
    @Singleton
    fun providePlayPurchaseVerifier(): com.pisces312.todogit.billing.PlayPurchaseVerifier =
        com.pisces312.todogit.billing.PlayPurchaseVerifier { true }

    @Provides
    @Singleton
    fun providePlayPurchaseStore(
        store: com.pisces312.todogit.billing.NoOpPlayPurchaseStore,
    ): com.pisces312.todogit.billing.PlayPurchaseStore = store

    @Provides
    fun getPlatformConfiguration() = PlatformConfiguration(
        // TodoGit: cloud accounts / remote sync removed; keep only local task flows.
        supportsTasksOrg = false,
        supportsCaldav = false,
        supportsGoogleTasks = false,
        supportsMicrosoft = false,
        supportsOpenTasks = false,
        supportsEteSync = false,
        supportsBackupImport = true,
        supportsGeofences = true,
        supportsCalendarEvents = true,
        appStore = AppStore.FDROID,
        isAndroid = true,
        isLibre = true,
        supportsWidgets = true,
        supportsLogExport = true,
        supportsNotificationTroubleshooting = true,
        supportsSystemNotificationSettings = true,
        supportsOngoingNotifications = AndroidUtilities.preUpsideDownCake(),
        supportsBundledNotifications = true,
        supportsVoiceReminders = true,
        supportsCompletionSound = true,
        supportsSwipeToSnooze = true,
        supportsRingMode = true,
        supportsDynamicColor = DynamicColors.isDynamicColorAvailable(),
        supportsLauncherIcon = true,
        supportsMarkdownToggle = true,
        supportsWallpaperTheme = true,
        supportsAutoNightTheme = true,
        supportsLanguageSelection = true,
    )

    @Provides
    fun getLocationService(service: LocationServiceAndroid): LocationService = service

    @Provides
    fun getMapFragment(osm: OsmMapFragment): MapFragment = osm

    @Provides
    fun getGeocoder(nominatim: GeocoderNominatim): Geocoder = nominatim
}
