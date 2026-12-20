package com.dangerfield.movingeyes.libraries.navigation.impl

import com.dangerfield.movingeyes.libraries.core.Catching
import com.dangerfield.movingeyes.libraries.core.logging.KLog
import com.dangerfield.movingeyes.libraries.navigation.WebLinkLauncher
import me.tatarka.inject.annotations.Inject
import platform.Foundation.NSURL
import platform.SafariServices.SFSafariViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import software.amazon.lastmile.kotlin.inject.anvil.AppScope
import software.amazon.lastmile.kotlin.inject.anvil.ContributesBinding
import software.amazon.lastmile.kotlin.inject.anvil.SingleIn

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class IosWebLinkLauncher internal constructor(
    private val openUrl: (NSURL, (Boolean) -> Unit) -> Unit,
    private val showPage: (NSURL) -> Boolean,
) : WebLinkLauncher {

    @Inject
    constructor() : this(
        openUrl = { target, completion ->
            UIApplication.sharedApplication.openURL(
                url = target,
                options = emptyMap<Any?, Any?>(),
                completionHandler = completion,
            )
        },
        showPage = ::presentInSafari,
    )

    override fun open(url: String): Catching<Unit> = Catching {
        val target = requireNotNull(NSURL.URLWithString(url))
        require(target.scheme?.lowercase() in setOf("http", "https") && !target.host.isNullOrBlank()) {
            "Expected a web URL"
        }
        openUrl(target) { opened ->
            if (!opened) {
                Catching { showPage(target) }
                    .onSuccess { shown ->
                        if (!shown) KLog.w { "No active window for a link to ${target.host}" }
                    }
                    .onFailure { KLog.w(it) { "Could not show a link to ${target.host}" } }
            }
        }
    }
}

private fun presentInSafari(url: NSURL): Boolean {
    val window = UIApplication.sharedApplication.connectedScenes
        .asSequence()
        .filterIsInstance<UIWindowScene>()
        .flatMap { it.windows.filterIsInstance<UIWindow>().asSequence() }
        .firstOrNull { it.isKeyWindow() } ?: return false
    var host: UIViewController = window.rootViewController ?: return false
    while (true) {
        host = host.presentedViewController ?: break
    }
    host.presentViewController(SFSafariViewController(uRL = url), animated = true, completion = null)
    return true
}
