package com.wangjingfei.hometv.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Test

class AppUpdateArchiveTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun readsCertificateFromDownloadedApkNamedForOemCompatibility() {
        val source = File(context.applicationInfo.sourceDir)
        val downloaded = File(context.cacheDir, "update-inspection.download.apk")
        source.copyTo(downloaded, overwrite = true)

        try {
            val archive = inspectArchivePackage(context, downloaded)
            val installed = inspectInstalledPackage(context)

            assertThat(archive).isNotNull()
            assertThat(archive!!.info.packageName).isEqualTo(context.packageName)
            assertThat(archive.certificateDigests).isNotEmpty()
            assertThat(archive.certificateDigests.intersect(installed.certificateDigests)).isNotEmpty()
        } finally {
            downloaded.delete()
        }
    }
}
