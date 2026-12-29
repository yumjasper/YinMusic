package com.ttmusic.app;
import static com.ttmusic.app.CarControllerPolicy.Caller.*;
import static com.ttmusic.app.CarControllerPolicy.Operation.*;

public final class CarControllerPolicyTest {
    private static int count;
    private static void ok(boolean condition,String label) {
        if (!condition) throw new AssertionError(label);
        count++; System.out.println("PASS "+label);
    }
    private static CarControllerPolicy.Caller identify(int uid, boolean own, boolean oemVerified, boolean trusted) {
        return CarControllerPolicy.identify(uid, 20001, 1000, own, oemVerified, trusted);
    }
    public static void main(String[] args) {
        // Pure synthetic facts, no Android process masquerading, OEM broadcast or device state.
        ok(identify(-1,false,false,false)==UNKNOWN,"missing sender/controller UID");
        ok(identify(-1,false,true,true)==UNKNOWN,"unavailable UID cannot be upgraded by other hints");
        ok(identify(1000,false,false,false)==SYSTEM,"verified Android system UID");
        ok(identify(20001,true,false,false)==OWN_APP,"own package and UID");
        ok(identify(20001,false,false,false)==UNKNOWN,"own UID without matched app package is not own identity");
        ok(identify(20002,true,false,false)==UNKNOWN,"spoofed own name with other UID");
        ok(identify(25000,false,true,false)==OEM_SYSTEM,"adapter-confirmed OEM package UID and system flag");
        ok(identify(25000,false,false,false)==UNKNOWN,"ordinary or unnamed UID, including unverified OEM claim");
        ok(identify(25001,false,false,true)==TRUSTED_MEDIA,"framework-trusted actual media controller");
        ok(!CarControllerPolicy.allowsPrivateBydBroadcast(UNKNOWN,true,true,false,true),"API<34/withheld identity rejects private broadcast");
        ok(!CarControllerPolicy.allowsPrivateBydBroadcast(SYSTEM,true,true,false,true),"system identity not presumed when unavailable");
        ok(!CarControllerPolicy.allowsPrivateBydBroadcast(UNKNOWN,true,true,true,true),"unknown identified sender rejected");
        ok(!CarControllerPolicy.allowsPrivateBydBroadcast(OWN_APP,true,true,true,true),"ordinary/own app cannot masquerade as OEM sender");
        ok(!CarControllerPolicy.allowsPrivateBydBroadcast(TRUSTED_MEDIA,true,true,true,true),"media trust alone is not OEM broadcast authorization");
        ok(CarControllerPolicy.allowsPrivateBydBroadcast(OEM_SYSTEM,true,true,true,true),"verified OEM private broadcast on DiLink");
        ok(CarControllerPolicy.allowsPrivateBydBroadcast(SYSTEM,true,true,true,true),"system broker private broadcast on DiLink");
        ok(!CarControllerPolicy.allowsPrivateBydBroadcast(OEM_SYSTEM,false,true,true,true),"OEM name cannot enable private DiLink actions on ordinary phone");
        ok(!CarControllerPolicy.allowsPrivateBydBroadcast(SYSTEM,true,false,true,true),"explicit car off rejects private OEM path");
        ok(!CarControllerPolicy.allowsPrivateBydBroadcast(SYSTEM,true,true,true,false),"unrecognized private action denied");
        for (boolean car : new boolean[]{false,true}) {
            ok(CarControllerPolicy.allows(STANDARD_TRANSPORT,UNKNOWN,false,car),"existing queue standard controls independent of unknown private trust, car="+car);
            ok(!CarControllerPolicy.allows(SEARCH,UNKNOWN,false,car),"unknown search denied, car="+car);
            ok(!CarControllerPolicy.allows(CAR_LIBRARY,UNKNOWN,false,car),"unknown private library denied, car="+car);
            ok(!CarControllerPolicy.trustedBrowser(UNKNOWN,false,car),"ordinary app browser denied, car="+car);
            ok(CarControllerPolicy.allows(SEARCH,SYSTEM,false,car),"trusted system search unchanged, car="+car);
            ok(CarControllerPolicy.allows(SEARCH,TRUSTED_MEDIA,false,car),"framework media search unchanged, car="+car);
            ok(CarControllerPolicy.allows(CAR_LIBRARY,TRUSTED_MEDIA,false,car)==car,"already trusted car library/queue enabled only in user-enabled car mode");
            ok(!CarControllerPolicy.trustedBrowser(OEM_SYSTEM,false,car),"OEM-only identity insufficient outside genuine BYD");
        }
        ok(CarControllerPolicy.trustedBrowser(OEM_SYSTEM,true,true),"verified actual BYD browser root");
        ok(!CarControllerPolicy.trustedBrowser(OEM_SYSTEM,true,false),"OEM-only browser access revoked when car mode off");
        ok(CarControllerPolicy.allows(SEARCH,OEM_SYSTEM,true,true),"verified BYD search");
        ok(CarControllerPolicy.allows(CAR_LIBRARY,OEM_SYSTEM,true,true),"verified BYD private library/queue");
        ok(!CarControllerPolicy.allows(CAR_LIBRARY,OWN_APP,true,false),"car-only media callbacks disabled in noncar mode; local direct UI is unaffected");
        ok(CarControllerPolicy.allows(CAR_LIBRARY,SYSTEM,false,true),"ordinary phone car UI preserves trusted system controller queue path");
        System.out.println("PASS_COUNT="+count);
    }
}
