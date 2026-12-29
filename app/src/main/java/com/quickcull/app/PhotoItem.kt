package com.quickcull.app

import android.net.Uri

data class PhotoItem(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    var deleted: Boolean = false,
    var kept: Boolean = false
)
