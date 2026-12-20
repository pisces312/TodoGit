package com.pisces312.todogit.injection

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import dagger.hilt.android.scopes.ViewModelScoped
import com.pisces312.todogit.location.PlaceSearch
import com.pisces312.todogit.location.PlaceSearchMapbox

@Module
@InstallIn(ViewModelComponent::class)
class ViewModelModule {
    @Provides
    @ViewModelScoped
    fun getPlaceSearchProvider(mapbox: PlaceSearchMapbox): PlaceSearch = mapbox
}