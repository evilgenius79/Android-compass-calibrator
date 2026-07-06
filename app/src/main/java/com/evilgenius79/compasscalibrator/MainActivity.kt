package com.evilgenius79.compasscalibrator

import android.content.res.ColorStateList
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Single-activity compass calibration tool.
 *
 * Heading is computed from the raw accelerometer + magnetometer (rather than the
 * fused rotation vector) so that what you see on screen directly reflects the
 * quality of the magnetometer — which is the sensor being calibrated.
 */
class MainActivity : AppCompatActivity(), SensorEventListener {

    private enum class Screen { COMPASS, CALIBRATE, RESULT }

    companion object {
        private const val ACCURACY_UNKNOWN = -1

        /** Smoothing factor for the accelerometer / magnetometer low-pass filter. */
        private const val LOW_PASS_ALPHA = 0.15f

        /** Earth's magnetic field is ~25-65 uT anywhere on the surface. */
        private const val FIELD_MIN_UT = 25f
        private const val FIELD_MAX_UT = 65f

        /** Tilt (degrees from horizontal) beyond which the heading warning shows. */
        private const val TILT_WARN_DEGREES = 30f

        /** How long HIGH accuracy must be held for calibration to auto-complete. */
        private const val HIGH_HOLD_MS = 3000L

        /** Minimum interval between text/UI refreshes, to avoid churning views. */
        private const val UI_REFRESH_MS = 150L

        private val CARDINALS = arrayOf(
            "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
            "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"
        )
    }

    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null

    private val accel = FloatArray(3)
    private val magnet = FloatArray(3)
    private var haveAccel = false
    private var haveMag = false
    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    // Heading smoothed as a unit vector so 359 -> 1 degree doesn't swing the needle.
    private var headingSin = 0.0
    private var headingCos = 0.0
    private var haveHeading = false

    private var magAccuracy = ACCURACY_UNKNOWN
    private var fieldStrengthUt = 0f
    private var tiltDegrees = 0f

    private var screen = Screen.COMPASS
    private var beforeAccuracy = ACCURACY_UNKNOWN
    private var highSinceMs = 0L
    private var lastUiUpdateMs = 0L

    // Views
    private lateinit var compassScreen: View
    private lateinit var calibrateScreen: View
    private lateinit var resultScreen: View
    private lateinit var compassView: CompassView
    private lateinit var headingText: TextView
    private lateinit var cardinalText: TextView
    private lateinit var accuracyPill: TextView
    private lateinit var fieldText: TextView
    private lateinit var tiltWarning: TextView
    private lateinit var calibrateButton: Button
    private lateinit var figure8View: Figure8View
    private lateinit var calibrateAccuracyPill: TextView
    private lateinit var calibrateHint: TextView
    private lateinit var finishButton: Button
    private lateinit var beforePill: TextView
    private lateinit var afterPill: TextView
    private lateinit var resultMessage: TextView
    private lateinit var doneButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        compassScreen = findViewById(R.id.compassScreen)
        calibrateScreen = findViewById(R.id.calibrateScreen)
        resultScreen = findViewById(R.id.resultScreen)
        compassView = findViewById(R.id.compassView)
        headingText = findViewById(R.id.headingText)
        cardinalText = findViewById(R.id.cardinalText)
        accuracyPill = findViewById(R.id.accuracyPill)
        fieldText = findViewById(R.id.fieldText)
        tiltWarning = findViewById(R.id.tiltWarning)
        calibrateButton = findViewById(R.id.calibrateButton)
        figure8View = findViewById(R.id.figure8View)
        calibrateAccuracyPill = findViewById(R.id.calibrateAccuracyPill)
        calibrateHint = findViewById(R.id.calibrateHint)
        finishButton = findViewById(R.id.finishButton)
        beforePill = findViewById(R.id.beforePill)
        afterPill = findViewById(R.id.afterPill)
        resultMessage = findViewById(R.id.resultMessage)
        doneButton = findViewById(R.id.doneButton)

        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        if (magnetometer == null) {
            accuracyPill.text = getString(R.string.no_magnetometer)
            calibrateButton.isEnabled = false
        }

        calibrateButton.setOnClickListener { startCalibration() }
        finishButton.setOnClickListener { finishCalibration() }
        doneButton.setOnClickListener { showScreen(Screen.COMPASS) }
    }

    override fun onResume() {
        super.onResume()
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        magnetometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
    }

    // ------------------------------------------------------------------ sensors

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                lowPass(event.values, accel)
                haveAccel = true
                updateTilt()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                lowPass(event.values, magnet)
                haveMag = true
                magAccuracy = event.accuracy
                fieldStrengthUt = sqrt(
                    event.values[0] * event.values[0] +
                        event.values[1] * event.values[1] +
                        event.values[2] * event.values[2]
                )
            }
        }

        if (haveAccel && haveMag) {
            updateHeading()
        }
        updateCalibrationProgress()

        val now = SystemClock.elapsedRealtime()
        if (now - lastUiUpdateMs >= UI_REFRESH_MS) {
            lastUiUpdateMs = now
            refreshUi()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            magAccuracy = accuracy
        }
    }

    private fun lowPass(input: FloatArray, output: FloatArray) {
        if (output[0] == 0f && output[1] == 0f && output[2] == 0f) {
            input.copyInto(output)
            return
        }
        for (i in 0..2) {
            output[i] += LOW_PASS_ALPHA * (input[i] - output[i])
        }
    }

    private fun updateHeading() {
        if (!SensorManager.getRotationMatrix(rotationMatrix, null, accel, magnet)) return
        SensorManager.getOrientation(rotationMatrix, orientationAngles)
        val azimuth = orientationAngles[0].toDouble() // radians, -pi..pi

        if (!haveHeading) {
            headingSin = sin(azimuth)
            headingCos = cos(azimuth)
            haveHeading = true
        } else {
            // Smooth on the unit circle to avoid the 0/360 wrap-around jump.
            headingSin += 0.25 * (sin(azimuth) - headingSin)
            headingCos += 0.25 * (cos(azimuth) - headingCos)
        }
    }

    private fun currentHeadingDegrees(): Float {
        val deg = Math.toDegrees(atan2(headingSin, headingCos)).toFloat()
        return (deg + 360f) % 360f
    }

    private fun updateTilt() {
        val norm = sqrt(accel[0] * accel[0] + accel[1] * accel[1] + accel[2] * accel[2])
        if (norm > 0.1f) {
            val cosTilt = (accel[2] / norm).coerceIn(-1f, 1f)
            tiltDegrees = Math.toDegrees(kotlin.math.acos(cosTilt).toDouble()).toFloat()
        }
    }

    // ------------------------------------------------------------- calibration

    private fun startCalibration() {
        beforeAccuracy = magAccuracy
        highSinceMs = 0L
        showScreen(Screen.CALIBRATE)
    }

    private fun updateCalibrationProgress() {
        if (screen != Screen.CALIBRATE) return
        val now = SystemClock.elapsedRealtime()
        if (magAccuracy == SensorManager.SENSOR_STATUS_ACCURACY_HIGH) {
            if (highSinceMs == 0L) highSinceMs = now
            if (now - highSinceMs >= HIGH_HOLD_MS) finishCalibration()
        } else {
            highSinceMs = 0L
        }
    }

    private fun finishCalibration() {
        if (screen != Screen.CALIBRATE) return
        styleAccuracyPill(beforePill, beforeAccuracy)
        styleAccuracyPill(afterPill, magAccuracy)
        resultMessage.text = getString(
            when {
                magAccuracy == SensorManager.SENSOR_STATUS_ACCURACY_HIGH &&
                    beforeAccuracy < SensorManager.SENSOR_STATUS_ACCURACY_HIGH ->
                    R.string.result_improved
                magAccuracy == SensorManager.SENSOR_STATUS_ACCURACY_HIGH ->
                    R.string.result_already_high
                magAccuracy > beforeAccuracy -> R.string.result_partial
                else -> R.string.result_no_change
            }
        )
        showScreen(Screen.RESULT)
    }

    // -------------------------------------------------------------------- UI

    private fun showScreen(target: Screen) {
        screen = target
        compassScreen.visibility = if (target == Screen.COMPASS) View.VISIBLE else View.GONE
        calibrateScreen.visibility = if (target == Screen.CALIBRATE) View.VISIBLE else View.GONE
        resultScreen.visibility = if (target == Screen.RESULT) View.VISIBLE else View.GONE
        if (target == Screen.CALIBRATE) figure8View.startAnimation() else figure8View.stopAnimation()
    }

    private fun refreshUi() {
        when (screen) {
            Screen.COMPASS -> refreshCompassScreen()
            Screen.CALIBRATE -> refreshCalibrateScreen()
            Screen.RESULT -> Unit // static once shown
        }
    }

    private fun refreshCompassScreen() {
        if (haveHeading) {
            val heading = currentHeadingDegrees()
            compassView.headingDegrees = heading
            val rounded = heading.roundToInt() % 360
            headingText.text = getString(R.string.heading_format, rounded)
            cardinalText.text = CARDINALS[((heading + 11.25f) / 22.5f).toInt() % 16]
        }
        compassView.accuracyColor = accuracyColor(magAccuracy)
        styleAccuracyPill(accuracyPill, magAccuracy)

        if (haveMag) {
            val inRange = fieldStrengthUt in FIELD_MIN_UT..FIELD_MAX_UT
            fieldText.text = getString(
                if (inRange) R.string.field_ok else R.string.field_warning,
                fieldStrengthUt.roundToInt()
            )
            fieldText.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (inRange) R.color.text_secondary else R.color.accuracy_low
                )
            )
        }

        tiltWarning.visibility =
            if (haveAccel && tiltDegrees > TILT_WARN_DEGREES) View.VISIBLE else View.INVISIBLE
    }

    private fun refreshCalibrateScreen() {
        styleAccuracyPill(calibrateAccuracyPill, magAccuracy)
        calibrateHint.text = getString(
            when (magAccuracy) {
                SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> R.string.hint_high
                SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> R.string.hint_medium
                else -> R.string.hint_keep_going
            }
        )
    }

    private fun styleAccuracyPill(pill: TextView, accuracy: Int) {
        pill.text = getString(accuracyLabel(accuracy))
        pill.backgroundTintList = ColorStateList.valueOf(accuracyColor(accuracy))
    }

    private fun accuracyLabel(accuracy: Int): Int = when (accuracy) {
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> R.string.accuracy_high
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> R.string.accuracy_medium
        SensorManager.SENSOR_STATUS_ACCURACY_LOW -> R.string.accuracy_low
        SensorManager.SENSOR_STATUS_UNRELIABLE -> R.string.accuracy_unreliable
        else -> R.string.accuracy_unknown
    }

    private fun accuracyColor(accuracy: Int): Int = ContextCompat.getColor(
        this,
        when (accuracy) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> R.color.accuracy_high
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> R.color.accuracy_medium
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> R.color.accuracy_low
            SensorManager.SENSOR_STATUS_UNRELIABLE -> R.color.accuracy_unreliable
            else -> R.color.accuracy_unknown
        }
    )
}
