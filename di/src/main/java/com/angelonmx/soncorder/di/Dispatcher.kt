package com.angelonmx.soncorder.di

import javax.inject.Qualifier

class Dispatcher {

    @Qualifier
    @Retention(AnnotationRetention.BINARY)
    annotation class Default

    @Qualifier
    @Retention(AnnotationRetention.BINARY)
    annotation class Io

    @Qualifier
    @Retention(AnnotationRetention.BINARY)
    annotation class Main

}
