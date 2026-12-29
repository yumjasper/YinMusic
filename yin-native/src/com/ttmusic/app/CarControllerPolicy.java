package com.ttmusic.app;

/**
 * Pure authorization policy. User interface mode never proves a caller's identity.
 * Android adapters provide only verified evidence, never Intent extras.
 */
final class CarControllerPolicy {
    enum Caller { UNKNOWN, OWN_APP, SYSTEM, OEM_SYSTEM, TRUSTED_MEDIA }
    enum Operation { STANDARD_TRANSPORT, SEARCH, CAR_LIBRARY }
    private CarControllerPolicy() {}

    static Caller identify(int uid, int ownUid, int systemUid, boolean ownPackage,
                           boolean verifiedOemSystemPackage, boolean trustedByFramework) {
        if (uid < 0) return Caller.UNKNOWN;
        if (uid == systemUid) return Caller.SYSTEM;
        if (uid == ownUid && ownPackage) return Caller.OWN_APP;
        if (trustedByFramework) return Caller.TRUSTED_MEDIA;
        if (verifiedOemSystemPackage) return Caller.OEM_SYSTEM;
        return Caller.UNKNOWN;
    }

    static boolean allowsPrivateBydBroadcast(Caller caller, boolean actualByd, boolean carEnabled,
                                             boolean senderIdentityAvailable, boolean knownPrivateAction) {
        return actualByd && carEnabled && senderIdentityAvailable && knownPrivateAction
                && (caller == Caller.SYSTEM || caller == Caller.OEM_SYSTEM);
    }

    static boolean trustedBrowser(Caller caller, boolean actualByd, boolean carEnabled) {
        return caller == Caller.OWN_APP || caller == Caller.SYSTEM || caller == Caller.TRUSTED_MEDIA
                || (caller == Caller.OEM_SYSTEM && actualByd && carEnabled);
    }

    static boolean allows(Operation operation, Caller caller, boolean actualByd, boolean carEnabled) {
        // This means controls of the currently selected queue, never a fallback search/library action.
        if (operation == Operation.STANDARD_TRANSPORT) return true;
        if (!trustedBrowser(caller, actualByd, carEnabled)) return false;
        if (operation == Operation.SEARCH) return true;
        return operation == Operation.CAR_LIBRARY && carEnabled;
    }
}
