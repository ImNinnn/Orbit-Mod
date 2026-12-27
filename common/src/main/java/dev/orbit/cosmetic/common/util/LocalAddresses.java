package dev.orbit.cosmetic.common.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Server addresses that are this computer or something in its home network, not on the internet. */
public final class LocalAddresses {
	private static final Pattern IPV4 = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.\\d{1,3}\\.\\d{1,3}\\.?");

	private LocalAddresses() {
	}

	/** Whether an address ("192.168.1.5:25565", "localhost") says it is a local one, without looking it up. */
	public static boolean is(String address) {
		String host = address.trim().toLowerCase(Locale.ROOT);
		if (host.startsWith("[")) {
			// (An IPv6 address: only global ones, 2000::/3, are on the internet.)
			return !host.startsWith("[2") && !host.startsWith("[3");
		}
		if (host.indexOf(':') == host.lastIndexOf(':') && host.indexOf(':') >= 0) {
			host = host.substring(0, host.indexOf(':'));
		}
		Matcher ip = IPV4.matcher(host);
		if (ip.matches()) {
			int a = Integer.parseInt(ip.group(1));
			int b = Integer.parseInt(ip.group(2));
			return a == 0 || a == 10 || a == 127 || a == 192 && b == 168 || a == 172 && b >= 16 && b < 32 || a == 169 && b == 254 || a == 100 && b >= 64 && b < 128;
		}
		// A name without a dot is a device in the home network, and a number alone another way of writing an IP.
		return !host.contains(".") || host.endsWith(".local") || host.endsWith(".localhost") || host.endsWith(".lan") || host.endsWith(".home.arpa")
			|| host.matches("[0-9.]+|0x.*");
	}
}
