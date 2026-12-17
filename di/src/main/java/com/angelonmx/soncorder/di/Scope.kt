package com.angelonmx.soncorder.di

import javax.inject.Qualifier

class Scope {

    @Qualifier
    @Retention(AnnotationRetention.BINARY)
    annotation class App

}
