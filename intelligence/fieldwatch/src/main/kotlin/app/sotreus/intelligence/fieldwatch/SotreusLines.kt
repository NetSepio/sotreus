package app.sotreus.intelligence.fieldwatch

/** English that Sotreus adds to the ported tables. */
internal object SotreusLines {
    val all: List<EnglishLine> = listOf(
        en("sotreus.edge.channel.none", "The Edge heard no other access points on this channel", LanguageSlot.BODY),
        en("sotreus.edge.channel.other", "The Edge heard 1 other access point on this channel", LanguageSlot.BODY),
        en("sotreus.edge.channel.others", "The Edge heard {n} other access points on this channel", LanguageSlot.BODY),
        en("sotreus.edge.heard", "Heard by the Edge", LanguageSlot.BODY),
        en("sotreus.wifi.channel", "Channel", LanguageSlot.CONTROL),
        en("sotreus.wifi.same", "Other radios with this name", LanguageSlot.BODY),
        en("sotreus.wifi.elements", "Wi-Fi elements", LanguageSlot.CONTROL),
        en("sotreus.rid.auth.value", "{type}, not checked", LanguageSlot.BODY),
        en("sotreus.smarttag.state", "SmartTag", LanguageSlot.CONTROL),
        en("sotreus.findmy", "Find My", LanguageSlot.CONTROL),
        en("sotreus.rid.group", "{n} Remote ID aircraft first heard within {s} seconds", LanguageSlot.BODY),
    )
}
