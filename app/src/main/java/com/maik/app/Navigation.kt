package com.maik.app

/** Where Back goes from [screen], given where the user came from. */
fun backTarget(screen: Screen, returnTo: Screen, currentId: String?): Screen = when (screen) {
    Screen.Setup, Screen.Settings -> if (returnTo == Screen.Chat && currentId != null) Screen.Chat else Screen.List
    else -> Screen.List
}

/**
 * Whether moving from [from] to [to] reads as going back, so the screens slide the
 * way the user expects: towards the list is back, deeper into Settings or a download
 * is forward. A download finishing into a brand-new chat ([toEmptyChat]) is the first
 * run moving on, so it goes forward even though the chat sits above Setup.
 */
fun goesBack(from: Screen, to: Screen, toEmptyChat: Boolean): Boolean {
    if (from == Screen.Setup && to == Screen.Chat && toEmptyChat) return false
    return depth(to) < depth(from)
}

private fun depth(screen: Screen): Int = when (screen) {
    Screen.List -> 0
    Screen.Chat -> 1
    Screen.Settings -> 2
    Screen.Setup -> 3
}
