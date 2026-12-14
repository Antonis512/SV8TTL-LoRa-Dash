package org.overmesh.android;

/** Which link a saved radio uses, from its saved address: empty = USB, tcp://… = TCP/Wi-Fi, otherwise Bluetooth. */
final class KnownRadioTransport {
    private KnownRadioTransport() {}
    static boolean bluetooth(String address) {
        return address!=null&&!address.isEmpty()&&!address.startsWith("tcp://");
    }
}
