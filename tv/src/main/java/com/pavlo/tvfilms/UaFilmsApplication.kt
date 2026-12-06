package com.pavlo.tvfilms

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.pavlo.tvfilms.core.ui.CoilSetup
import com.pavlo.tvfilms.di.AppContainer

class UaFilmsApplication : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader {
        return CoilSetup.createTvImageLoader(this)
    }
}
