package it.ntngram.app;

import android.view.View;
import androidx.compose.foundation.text.contextmenu.internal.AndroidTextContextMenuToolbarProvider;
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider;
import androidx.compose.ui.layout.LayoutCoordinates;
import kotlin.jvm.functions.Function0;

// Il menù della selezione di Compose, quello che si aprirebbe da solo. In Java perché da Kotlin la classe non è
// accessibile: crearlo qui serve a riordinarne le voci senza riscriverlo. Se un aggiornamento di Compose la cambia,
// l'app non compila più e ce ne si accorge subito.
final class SystemTextMenu {
    private final AndroidTextContextMenuToolbarProvider menu;

    SystemTextMenu(View view, Function0<? extends LayoutCoordinates> coordinates) {
        menu = new AndroidTextContextMenuToolbarProvider(view, null, coordinates);
    }

    TextContextMenuProvider getProvider() {
        return menu;
    }

    void start() {
        menu.start();
    }

    void dispose() {
        menu.dispose();
    }
}
