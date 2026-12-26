package it.ntngram.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Insets
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.WindowInsetsAnimationControlListener
import android.view.WindowInsetsAnimationController
import android.view.animation.PathInterpolator
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.roundToInt

// Su Nothing OS, mentre compare, Gboard dichiara solo l'altezza della striscia in basso (132 px invece di 924):
// quella vera arriva ad animazione finita, e fino ad allora il campo di scrittura resta dietro la tastiera.
// Qui l'altezza vera si ricorda dalla volta prima e si usa al posto di quella dichiarata, prima che gli
// insets arrivino a Compose. Per lo stesso motivo la tastiera comparirebbe di colpo quasi a tutta altezza:
// in quel caso l'animazione la guida l'app, con il campo che sale e la tastiera che compare sotto di lui.
// Vale per tutte le schermate della finestra.
internal fun Window.fixKeyboardInsets() {
    val content = findViewById<View>(android.R.id.content) ?: return
    val fix = KeyboardFix(content)
    content.setOnApplyWindowInsetsListener { view, insets -> view.onApplyWindowInsets(fix.applied(insets)) }
    content.setWindowInsetsAnimationCallback(fix)
}

// Le finestre a tutto schermo (GIF, anteprima di invio) sono separate da quella dell'app.
@Composable
internal fun FixDialogKeyboard() {
    val view = LocalView.current
    DisposableEffect(view) {
        (view.parent as? DialogWindowProvider)?.window?.fixKeyboardInsets()
        onDispose {}
    }
}

private class KeyboardFix(private val view: View) : WindowInsetsAnimation.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
    private val ime = WindowInsets.Type.ime()
    private val heights = view.context.getSharedPreferences("keyboard", Context.MODE_PRIVATE)

    // La tastiera era chiusa e si sta aprendo.
    private var opening = false

    // Altezza vera da usare al posto di quella dichiarata; 0 se quella dichiarata va bene.
    private var target = 0

    // L'animazione dell'app al posto di quella di Android.
    private var rise: Rise? = null

    // Una per ogni misura dello schermo: girando il telefono la tastiera cambia altezza.
    private val key get() = view.resources.displayMetrics.run { "${widthPixels}x$heightPixels" }

    private fun current(): Int = view.rootWindowInsets?.getInsets(ime)?.bottom ?: 0

    override fun onPrepare(animation: WindowInsetsAnimation) {
        if (animation.typeMask and ime == 0 || rise?.waiting == true) return
        opening = current() == 0
        target = 0
    }

    // Insets di arrivo: durante l'apertura arrivano subito prima dell'animazione.
    fun applied(insets: WindowInsets): WindowInsets {
        if (!opening) return insets
        rise?.let { return insets.withKeyboard(if (it.closing) 0f else 1f) }
        val declared = insets.getInsets(ime).bottom
        // Con una tastiera fisica la striscia bassa è quella giusta.
        val physical = view.resources.configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
        val known = heights.getInt(key, 0)
        target = if (declared > 0 && !physical && declared < known / 2) known else 0
        if (target > 0) {
            view.viewTreeObserver.removeOnPreDrawListener(takeOver)
            view.viewTreeObserver.addOnPreDrawListener(takeOver)
        }
        // Finché non parte l'animazione dell'app il campo resta dov'è.
        return insets.withKeyboard(0f)
    }

    // L'animazione di Android si può sostituire solo appena partita: prima, Android sbaglia il conto di quelle
    // attive e non ne consegna più i passi. Il fotogramma si salta, così la tastiera non si vede per un istante.
    private val takeOver = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            view.viewTreeObserver.removeOnPreDrawListener(this)
            val controller = view.windowInsetsController
            if (!opening || target == 0 || rise != null || controller == null) return true
            val mine = Rise()
            rise = mine
            controller.controlWindowInsetsAnimation(ime, RiseMillis, null, null, mine)
            return false
        }
    }

    override fun onProgress(insets: WindowInsets, running: MutableList<WindowInsetsAnimation>): WindowInsets =
        if (opening && running.any { it.typeMask and ime != 0 }) insets.withKeyboard(rise?.fraction ?: 0f) else insets

    override fun onEnd(animation: WindowInsetsAnimation) {
        // Mentre l'app prende il controllo finisce l'animazione di Android, non l'apertura.
        if (animation.typeMask and ime == 0 || rise?.waiting == true) return
        settle()
    }

    private fun settle() {
        val corrected = target != 0
        rise?.let { view.findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(it.back) }
        rise = null
        opening = false
        target = 0
        // Poco dopo l'altezza è quella vera: si ricorda per la prossima volta. Se quella ricordata
        // non valeva più (tastiera mobile o cambiata), gli insets si chiedono di nuovo.
        view.postDelayed({
            val height = current()
            if (opening || height == 0) return@postDelayed
            if (height != heights.getInt(key, 0)) {
                heights.edit().putInt(key, height).apply()
                if (corrected) view.requestApplyInsets()
            }
        }, SettleMillis)
    }

    private fun WindowInsets.withKeyboard(fraction: Float): WindowInsets {
        if (target == 0) return this
        val now = getInsets(ime)
        val bottom = (target * fraction).roundToInt()
        return WindowInsets.Builder(this).setInsets(ime, Insets.of(now.left, now.top, now.right, bottom)).build()
    }

    private inner class Rise : WindowInsetsAnimationControlListener {
        // Quanto è salito il campo, da 0 a 1.
        var fraction = 0f

        // Il controllo è stato chiesto e non è ancora arrivato.
        var waiting = true

        // Finché l'animazione è dell'app, Android non manda "indietro" alla tastiera: senza questo uscirebbe dalla chat.
        val back = OnBackInvokedCallback {
            close()
            animator?.reverse()
        }

        // Chiusa mentre si apriva: il campo torna giù da dove si trova.
        var closing = false

        private var animator: ValueAnimator? = null

        override fun onReady(controller: WindowInsetsAnimationController, types: Int) {
            waiting = false
            view.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, back)
            val hidden = controller.hiddenStateInsets.bottom
            // Android lascia spostare la tastiera solo dell'altezza dichiarata.
            val slide = (controller.shownStateInsets.bottom - hidden).coerceAtLeast(1)
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = RiseMillis
                interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
                addUpdateListener {
                    if (!controller.isReady) return@addUpdateListener
                    fraction = it.animatedValue as Float
                    // Nascosta finché il campo non le è sopra, poi sale attaccata a lui.
                    val shown = (1f - target * (1f - fraction) / slide).coerceIn(0f, 1f)
                    val bottom = hidden + (slide * shown).roundToInt()
                    controller.setInsetsAndAlpha(Insets.of(0, 0, 0, bottom), (shown * 2f).coerceAtMost(1f), fraction)
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (controller.isReady) controller.finish(!closing)
                    }
                })
                start()
            }
        }

        override fun onFinished(controller: WindowInsetsAnimationController) = Unit

        // Chiusa mentre si apriva, oppure controllo mai concesso (controller nullo).
        override fun onCancelled(controller: WindowInsetsAnimationController?) {
            val refused = waiting
            waiting = false
            animator?.cancel()
            if (!refused) {
                close()
            } else if (rise === this) {
                settle()
                view.requestApplyInsets()
            }
        }

        // Compose, a fine animazione, usa gli ultimi insets di arrivo: qui diventano quelli senza tastiera.
        private fun close() {
            closing = true
            view.rootWindowInsets?.let { view.dispatchApplyWindowInsets(it) }
        }
    }

    private companion object {
        const val SettleMillis = 150L

        // Come l'animazione di Android.
        const val RiseMillis = 285L
    }
}
