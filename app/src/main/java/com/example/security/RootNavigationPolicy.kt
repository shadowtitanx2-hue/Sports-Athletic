package com.example.security

import com.example.model.UserAccount
import com.example.model.UserRole

enum class UnauthenticatedRoute {
    WELCOME,
    ACCOUNT_SELECTOR,
    AUTH_LOGIN,
    AUTH_REGISTER_INVITE,
    PUBLIC_GUEST
}

enum class GuestRestrictedReason {
    PRIVATE_PORTAL,
    ENROLLMENT
}

enum class RootScreen {
    WELCOME,
    ACCOUNT_SELECTOR,
    MAINTENANCE,
    PUBLIC_SITE,
    AUTH_LOGIN,
    AUTH_REGISTER_INVITE,
    AUTHENTICATED_PORTAL
}

enum class RootTransitionKey {
    WELCOME,
    ACCOUNT_SELECTOR,
    MAINTENANCE,
    PUBLIC_SITE,
    AUTH,
    AUTHENTICATED_PORTAL
}

fun RootScreen.toTransitionKey(): RootTransitionKey = when (this) {
    RootScreen.WELCOME -> RootTransitionKey.WELCOME
    RootScreen.ACCOUNT_SELECTOR -> RootTransitionKey.ACCOUNT_SELECTOR
    RootScreen.MAINTENANCE -> RootTransitionKey.MAINTENANCE
    RootScreen.PUBLIC_SITE -> RootTransitionKey.PUBLIC_SITE
    RootScreen.AUTH_LOGIN, RootScreen.AUTH_REGISTER_INVITE -> RootTransitionKey.AUTH
    RootScreen.AUTHENTICATED_PORTAL -> RootTransitionKey.AUTHENTICATED_PORTAL
}

/**
 * Single authoritative UI routing state for top-level entry and session transitions.
 * Unauthenticated guest browsing is strictly ephemeral in-memory state and is NEVER
 * persisted as an authenticated account or institutional role.
 */
data class RootNavigationState(
    val unauthenticatedRoute: UnauthenticatedRoute = UnauthenticatedRoute.WELCOME,
    val authReturnRoute: UnauthenticatedRoute = UnauthenticatedRoute.WELCOME,
    val viewingPublicSiteWhileSignedIn: Boolean = false,
    val isAddingAccountMode: Boolean = false,
    val isUsingOtherAccountMode: Boolean = false,
    val highlightEnrollmentForAuthenticatedGuest: Boolean = false,
    val guestAuthPrompt: GuestRestrictedReason? = null,
    val accountSelectorDismissedThisLaunch: Boolean = false
)

object RootNavigationPolicy {

    fun openLogin(state: RootNavigationState, fromPublicSite: Boolean = false): RootNavigationState {
        val returnTarget = if (fromPublicSite) {
            UnauthenticatedRoute.PUBLIC_GUEST
        } else {
            UnauthenticatedRoute.WELCOME
        }
        return state.copy(
            unauthenticatedRoute = UnauthenticatedRoute.AUTH_LOGIN,
            authReturnRoute = returnTarget,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = false,
            guestAuthPrompt = null,
            highlightEnrollmentForAuthenticatedGuest = false,
            accountSelectorDismissedThisLaunch = true
        )
    }

    fun openInviteRegistration(
        state: RootNavigationState,
        fromPublicSite: Boolean = false
    ): RootNavigationState {
        val returnTarget = if (fromPublicSite) {
            UnauthenticatedRoute.PUBLIC_GUEST
        } else {
            UnauthenticatedRoute.WELCOME
        }
        return state.copy(
            unauthenticatedRoute = UnauthenticatedRoute.AUTH_REGISTER_INVITE,
            authReturnRoute = returnTarget,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = false,
            guestAuthPrompt = null,
            highlightEnrollmentForAuthenticatedGuest = false,
            accountSelectorDismissedThisLaunch = true
        )
    }

    fun switchAuthMode(state: RootNavigationState, isRegisterInvite: Boolean): RootNavigationState {
        val next = if (isRegisterInvite) {
            UnauthenticatedRoute.AUTH_REGISTER_INVITE
        } else {
            UnauthenticatedRoute.AUTH_LOGIN
        }
        return state.copy(unauthenticatedRoute = next)
    }

    fun continueAsGuest(state: RootNavigationState): RootNavigationState {
        return state.copy(
            unauthenticatedRoute = UnauthenticatedRoute.PUBLIC_GUEST,
            authReturnRoute = UnauthenticatedRoute.PUBLIC_GUEST,
            guestAuthPrompt = null,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = false,
            accountSelectorDismissedThisLaunch = true
        )
    }

    fun openAccountSelector(state: RootNavigationState): RootNavigationState {
        return state.copy(
            unauthenticatedRoute = UnauthenticatedRoute.WELCOME,
            authReturnRoute = UnauthenticatedRoute.WELCOME,
            viewingPublicSiteWhileSignedIn = false,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = false,
            guestAuthPrompt = null,
            accountSelectorDismissedThisLaunch = false
        )
    }

    fun dismissAccountSelector(state: RootNavigationState): RootNavigationState {
        return state.copy(accountSelectorDismissedThisLaunch = true)
    }

    fun openWelcomeFromAccountSelector(state: RootNavigationState): RootNavigationState {
        return state.copy(
            accountSelectorDismissedThisLaunch = true,
            unauthenticatedRoute = UnauthenticatedRoute.WELCOME,
            authReturnRoute = UnauthenticatedRoute.WELCOME,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = false,
            guestAuthPrompt = null
        )
    }

    fun openAddAccountFromSelector(state: RootNavigationState): RootNavigationState {
        return state.copy(
            accountSelectorDismissedThisLaunch = true,
            isAddingAccountMode = true,
            isUsingOtherAccountMode = false,
            unauthenticatedRoute = UnauthenticatedRoute.AUTH_LOGIN,
            authReturnRoute = UnauthenticatedRoute.ACCOUNT_SELECTOR,
            viewingPublicSiteWhileSignedIn = false,
            guestAuthPrompt = null
        )
    }

    fun openUseOtherAccountFromSelector(state: RootNavigationState): RootNavigationState {
        return state.copy(
            accountSelectorDismissedThisLaunch = true,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = true,
            unauthenticatedRoute = UnauthenticatedRoute.AUTH_LOGIN,
            authReturnRoute = UnauthenticatedRoute.ACCOUNT_SELECTOR,
            viewingPublicSiteWhileSignedIn = false,
            guestAuthPrompt = null
        )
    }

    fun openUseOtherAccount(state: RootNavigationState): RootNavigationState {
        return state.copy(
            isAddingAccountMode = false,
            isUsingOtherAccountMode = true,
            unauthenticatedRoute = UnauthenticatedRoute.AUTH_LOGIN,
            authReturnRoute = UnauthenticatedRoute.WELCOME,
            viewingPublicSiteWhileSignedIn = false,
            highlightEnrollmentForAuthenticatedGuest = false,
            accountSelectorDismissedThisLaunch = true
        )
    }

    fun requestRestrictedSectionAsGuest(
        state: RootNavigationState,
        reason: GuestRestrictedReason
    ): RootNavigationState {
        return state.copy(guestAuthPrompt = reason)
    }

    fun dismissGuestAuthPrompt(state: RootNavigationState): RootNavigationState {
        return state.copy(guestAuthPrompt = null)
    }

    fun navigateBackFromAuth(state: RootNavigationState, isSignedIn: Boolean): RootNavigationState {
        val openedFromSelector = state.authReturnRoute == UnauthenticatedRoute.ACCOUNT_SELECTOR
        if ((state.isAddingAccountMode || state.isUsingOtherAccountMode) && isSignedIn) {
            return state.copy(
                isAddingAccountMode = false,
                isUsingOtherAccountMode = false,
                authReturnRoute = UnauthenticatedRoute.WELCOME,
                accountSelectorDismissedThisLaunch = !openedFromSelector
            )
        }
        if (openedFromSelector) {
            return state.copy(
                unauthenticatedRoute = UnauthenticatedRoute.WELCOME,
                authReturnRoute = UnauthenticatedRoute.WELCOME,
                isAddingAccountMode = false,
                isUsingOtherAccountMode = false,
                guestAuthPrompt = null,
                accountSelectorDismissedThisLaunch = false
            )
        }
        val safeReturn = when (state.authReturnRoute) {
            UnauthenticatedRoute.PUBLIC_GUEST -> UnauthenticatedRoute.PUBLIC_GUEST
            else -> UnauthenticatedRoute.WELCOME
        }
        return state.copy(
            unauthenticatedRoute = safeReturn,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = false,
            guestAuthPrompt = null
        )
    }

    fun openPublicSiteWhileSignedIn(state: RootNavigationState): RootNavigationState {
        return state.copy(viewingPublicSiteWhileSignedIn = true)
    }

    fun returnToPrivatePortalWhileSignedIn(
        state: RootNavigationState,
        highlightEnrollment: Boolean = false
    ): RootNavigationState {
        return state.copy(
            viewingPublicSiteWhileSignedIn = false,
            highlightEnrollmentForAuthenticatedGuest = highlightEnrollment
        )
    }

    fun openAddAccount(state: RootNavigationState): RootNavigationState {
        return state.copy(
            isAddingAccountMode = true,
            isUsingOtherAccountMode = false,
            viewingPublicSiteWhileSignedIn = false,
            highlightEnrollmentForAuthenticatedGuest = false,
            authReturnRoute = UnauthenticatedRoute.WELCOME,
            accountSelectorDismissedThisLaunch = true
        )
    }

    fun onSessionAuthenticated(state: RootNavigationState): RootNavigationState {
        return state.copy(
            unauthenticatedRoute = UnauthenticatedRoute.WELCOME,
            authReturnRoute = UnauthenticatedRoute.WELCOME,
            viewingPublicSiteWhileSignedIn = false,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = false,
            guestAuthPrompt = null,
            accountSelectorDismissedThisLaunch = true
        )
    }

    /**
     * Prepares unauthenticated fallback route BEFORE FirebaseAuth.signOut() emits null,
     * preventing a transient frame of the public site. When at least 1 account is remembered
     * on the device, keeping [accountSelectorDismissedThisLaunch] = false routes straight to
     * [RootScreen.ACCOUNT_SELECTOR]; otherwise [RootScreen.WELCOME] is shown.
     */
    fun prepareForSignOut(state: RootNavigationState): RootNavigationState {
        return state.copy(
            unauthenticatedRoute = UnauthenticatedRoute.WELCOME,
            authReturnRoute = UnauthenticatedRoute.WELCOME,
            viewingPublicSiteWhileSignedIn = false,
            isAddingAccountMode = false,
            isUsingOtherAccountMode = false,
            highlightEnrollmentForAuthenticatedGuest = false,
            guestAuthPrompt = null,
            accountSelectorDismissedThisLaunch = false
        )
    }

    fun onSignedOut(): RootNavigationState = RootNavigationState(
        accountSelectorDismissedThisLaunch = false
    )

    fun resolveRootScreen(
        state: RootNavigationState,
        isSignedIn: Boolean,
        maintenanceEnabled: Boolean,
        savedAccountsCount: Int = 0
    ): RootScreen {
        if (isSignedIn) {
            val shouldShowSignedInSelector = !maintenanceEnabled &&
                savedAccountsCount >= 2 &&
                !state.accountSelectorDismissedThisLaunch
            return when {
                state.isAddingAccountMode || state.isUsingOtherAccountMode -> RootScreen.AUTH_LOGIN
                state.viewingPublicSiteWhileSignedIn ->
                    if (maintenanceEnabled) RootScreen.MAINTENANCE else RootScreen.PUBLIC_SITE
                shouldShowSignedInSelector -> RootScreen.ACCOUNT_SELECTOR
                else -> RootScreen.AUTHENTICATED_PORTAL
            }
        }
        if (maintenanceEnabled) {
            return when (state.unauthenticatedRoute) {
                UnauthenticatedRoute.AUTH_LOGIN -> RootScreen.AUTH_LOGIN
                UnauthenticatedRoute.AUTH_REGISTER_INVITE -> RootScreen.AUTH_REGISTER_INVITE
                else -> RootScreen.MAINTENANCE
            }
        }
        val shouldShowUnauthSelector = savedAccountsCount >= 1 &&
            !state.accountSelectorDismissedThisLaunch
        return when (state.unauthenticatedRoute) {
            UnauthenticatedRoute.WELCOME,
            UnauthenticatedRoute.ACCOUNT_SELECTOR ->
                if (shouldShowUnauthSelector) RootScreen.ACCOUNT_SELECTOR else RootScreen.WELCOME
            UnauthenticatedRoute.AUTH_LOGIN -> RootScreen.AUTH_LOGIN
            UnauthenticatedRoute.AUTH_REGISTER_INVITE -> RootScreen.AUTH_REGISTER_INVITE
            UnauthenticatedRoute.PUBLIC_GUEST -> RootScreen.PUBLIC_SITE
        }
    }

    fun shouldReturnBackToPublicSite(state: RootNavigationState, isSignedIn: Boolean): Boolean {
        return !isSignedIn && state.authReturnRoute == UnauthenticatedRoute.PUBLIC_GUEST
    }

    fun shouldReturnBackToAccountSelector(state: RootNavigationState, savedAccountsCount: Int): Boolean {
        return savedAccountsCount >= 1 && state.authReturnRoute == UnauthenticatedRoute.ACCOUNT_SELECTOR
    }

    fun canAccessAuthenticatedPortal(isSignedIn: Boolean): Boolean = isSignedIn

    fun canAccessPrivateInstitutionalData(isSignedIn: Boolean, role: UserRole?): Boolean {
        if (!isSignedIn || role == null) return false
        return role != UserRole.GUEST
    }

    fun resolveAuthenticatedPortalOrNull(
        isSignedIn: Boolean,
        account: UserAccount?,
        tokenRoleClaim: String? = null,
        emailVerified: Boolean = true
    ): PortalDestination? {
        if (!isSignedIn || account == null) return null
        return AuthSecurityHelpers.resolveAuthorizedDestination(
            account = account,
            tokenRoleClaim = tokenRoleClaim,
            emailVerified = emailVerified
        )
    }
}
