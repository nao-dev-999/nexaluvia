package com.nexaluvia.api.filter;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** Shared validation of the trusted BFF header; never resolve a hostname. */
public final class ClientIpAddress {
    private ClientIpAddress() {}

    // Only IP literals are allowed. Never emit arbitrary header text or resolve a hostname.
    public static String parse(String value) {
        if (value == null || value.length() > 45) return null;
        if (value.indexOf(':') >= 0 && value.matches("[0-9a-fA-F:.]+")) {
            try {
                InetAddress.getByName(value);
                return value;
            } catch (UnknownHostException ignored) {
                return null;
            }
        }
        if (!value.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return null;
        for (String octet : value.split("\\.")) {
            if (Integer.parseInt(octet) > 255 || (octet.length() > 1 && octet.startsWith("0"))) return null;
        }
        return value;
    }
}
