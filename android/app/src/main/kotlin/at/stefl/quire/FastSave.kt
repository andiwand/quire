package at.stefl.quire

import at.stefl.quire.store.Settings

/** Save without asking (spec/fast.md). */
object FastSave {
    /**
     * Where one tap on Pages saves to: the last place, or the phone when none was used yet or the
     * last place is gone. Null (Name & save opens as before) when the setting is off, or when the
     * phone has no folder that can be used: picking one needs the user.
     */
    fun target(settings: Settings, phoneFolderUsable: Boolean): Target? {
        if (!settings.saveWithoutAsking) return null
        settings.lastPlace
            ?.takeIf { it != Settings.PHONE }
            ?.let(settings::place)
            ?.let {
                return Target.WebDavPlace(it)
            }
        return Target.Phone.takeIf { phoneFolderUsable && settings.phoneFolder != null }
    }
}
