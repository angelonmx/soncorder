package com.angelonmx.soncorder.data.import_file

class NativeBridge {

    init {
        System.loadLibrary("dummy")
    }

    external fun copyFile(inputFd: Int, outputFd: Int): Boolean

}