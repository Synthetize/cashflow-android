package io.github.synthetize.cashflow

import com.google.androidbrowserhelper.trusted.LauncherActivity

/**
 * Opens Cashflow full screen inside Chrome (Trusted Web Activity), so Google sign-in,
 * Drive sync and web app updates work exactly as in the browser.
 *
 * Later phases override getLaunchingUrl() here to hand pending expenses read from
 * bank notifications to the web app.
 */
class MainActivity : LauncherActivity()
