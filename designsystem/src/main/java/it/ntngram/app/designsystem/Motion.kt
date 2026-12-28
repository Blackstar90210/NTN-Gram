package it.ntngram.app.designsystem

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

// La molla dell'app: supera un po' il punto d'arrivo e torna indietro.
fun <T> bounce(): SpringSpec<T> = spring(dampingRatio = 0.45f, stiffness = 420f)
