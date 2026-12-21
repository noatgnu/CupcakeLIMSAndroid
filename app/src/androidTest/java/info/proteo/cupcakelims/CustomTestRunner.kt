package info.proteo.cupcakelims

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication
import info.proteo.cupcakelims.bench.data.BenchAudioFeedback

class CustomTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle?) {
        if (arguments?.getString("allowAudio") != "true") {
            System.setProperty(BenchAudioFeedback.SILENCE_PROPERTY, "true")
        }
        super.onCreate(arguments)
    }

    override fun newApplication(cl: ClassLoader?, className: String?, context: Context?): Application =
        super.newApplication(cl, HiltTestApplication::class.java.name, context)
}
