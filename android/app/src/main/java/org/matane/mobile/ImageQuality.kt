package org.matane.mobile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

internal val pageWidths = listOf(720 to "720p",1080 to "1080p",0 to "原图")

// Decode at the nearest higher power-of-two size, then scale once to the display target.
internal fun previewOptions(width:Int, target:Int) = BitmapFactory.Options().apply {
    require(width>0 && target in 1..width)
    inSampleSize = Integer.highestOneBit(width/target)
    inScaled = true
    inDensity = width
    inTargetDensity = target * inSampleSize
}

internal fun coverThumbnail(bytes:ByteArray):ByteArray {
    val size=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,size)
    if (size.outWidth<=0 || size.outHeight<=0) return bytes
    val longest=maxOf(size.outWidth,size.outHeight)
    if (longest<=480 || longest>32768) return bytes
    val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,previewOptions(longest,480)) ?: return bytes
    try {
        val out=ByteArrayOutputStream()
        val format=if(bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        return if(bitmap.compress(format,84,out)) out.toByteArray() else bytes
    }finally{bitmap.recycle()}
}
