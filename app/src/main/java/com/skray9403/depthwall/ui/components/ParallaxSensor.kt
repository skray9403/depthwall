package com.skray9403.depthwall.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs

@Composable
fun rememberParallaxState(
    enabled: Boolean,
    maxTiltRadians: Float = 0.35f,
    smoothing: Float = 0.18f
): State<Offset> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val parallaxState = remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(context, lifecycleOwner, enabled, maxTiltRadians, smoothing) {
        if (!enabled) {
            parallaxState.value = Offset.Zero
            onDispose { }
        } else {
            val sensorManager =
                context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val rotationSensor =
                sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

            if (rotationSensor == null) {
                onDispose { }
            } else {
                val rotationMatrix = FloatArray(9)
                val orientation = FloatArray(3)
                var basePitch: Float? = null
                var baseRoll: Float? = null

                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        SensorManager.getOrientation(rotationMatrix, orientation)

                        val pitch = orientation[1]
                        val roll = orientation[2]

                        val refPitch = basePitch ?: pitch.also { basePitch = it }
                        val refRoll = baseRoll ?: roll.also { baseRoll = it }

                        val target = Offset(
                            x = ((roll - refRoll) / maxTiltRadians).coerceIn(-1f, 1f),
                            y = ((pitch - refPitch) / maxTiltRadians).coerceIn(-1f, 1f)
                        )

                        val smoothed = lerp(parallaxState.value, target, smoothing)
                        if (abs(smoothed.x - parallaxState.value.x) > 0.002f ||
                            abs(smoothed.y - parallaxState.value.y) > 0.002f
                        ) {
                            parallaxState.value = smoothed
                        }
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }

                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            basePitch = null
                            baseRoll = null
                            sensorManager.registerListener(
                                listener,
                                rotationSensor,
                                SensorManager.SENSOR_DELAY_UI
                            )
                        }
                        Lifecycle.Event.ON_PAUSE -> {
                            sensorManager.unregisterListener(listener)
                            parallaxState.value = Offset.Zero
                        }
                        else -> Unit
                    }
                }

                lifecycleOwner.lifecycle.addObserver(observer)

                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    sensorManager.unregisterListener(listener)
                }
            }
        }
    }

    return parallaxState
}
