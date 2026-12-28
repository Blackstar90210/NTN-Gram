package it.ntngram.app.tdlib

// Le scritte che questo modulo mette nei dati: le traduce l'app prima di creare il collegamento.
object TdLabels {
    var savedMessages = "Saved Messages"
    var user = "User"
    var you = "You"
    var secretChat = "Secret chat"
    var unavailable = "Message unavailable"
    var notice: (Notice) -> String = { "" }
}
