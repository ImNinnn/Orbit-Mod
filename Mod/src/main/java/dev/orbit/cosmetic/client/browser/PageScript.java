package dev.orbit.cosmetic.client.browser;

import java.util.Locale;
import java.util.UUID;

/**
 * What Orbit runs in every page of the in-game browser: new tabs, the browser's volume and where the page's video is.
 * Chromium offers a game none of these. The page tells Orbit things through its console, in lines that start with
 * {@link #SAYS}; Orbit asks through a function with the same made-up name.
 */
final class PageScript {
	/** Made up anew each time the game starts, so that no page's own messages are taken for these. */
	static final String SAYS = "orbit-" + UUID.randomUUID() + ":";
	/** After {@link #SAYS}: an address to open in a new tab. */
	static final String TAB = "tab:";
	/** After {@link #SAYS}: the largest video's x, y, width and height in the page's pixels (0 without one), and 0 for nothing that plays, 1 playing, 2 paused. */
	static final String MEDIA = "media:";

	/**
	 * New tabs: Chromium cancels every window a page wants to open when it is drawn in a game, without telling anyone.
	 * So links that would open one (and Ctrl or middle clicks) and window.open tell their address instead.
	 * <p>
	 * Volume: Chromium has none for a page. What the page sets on its videos and sounds is multiplied by the browser's
	 * volume, while the page still reads back what it set (its own volume slider stays where it is).
	 */
	private static final String SCRIPT = """
		(() => {
			const name = '@NAME@';
			if (window[name]) {
				return;
			}
			const print = console.debug.bind(console);
			const say = text => print(name + text);

			// ---- new tabs
			const tell = address => {
				try {
					say('tab:' + new URL(address, document.baseURI).href);
				} catch (e) {
				}
			};
			const elsewhere = target => {
				target = (target || document.querySelector('base[target]')?.target || '').toLowerCase();
				if (!target || target === '_self' || target === '_parent' || target === '_top') {
					return false;
				}
				try {
					return !window.top.frames[target];
				} catch (e) {
					return true;
				}
			};
			window.open = (address, target) => {
				if (address && target && !elsewhere(target)) {
					location.href = address;
					return window;
				}
				if (address && navigator.userActivation.isActive) {
					tell(address);
				}
				return null;
			};
			const clicked = event => {
				if (event.defaultPrevented || event.button > 1) {
					return;
				}
				const link = event.composedPath().find(part => part.href && (part.tagName === 'A' || part.tagName === 'AREA'));
				if (link && (event.button === 1 || event.ctrlKey || event.metaKey || elsewhere(link.target))) {
					event.preventDefault();
					tell(link.href);
				}
			};
			window.addEventListener('click', clicked);
			window.addEventListener('auxclick', clicked);

			// ---- volume
			let factor = @VOLUME@;
			const media = new Set();
			const asked = new WeakMap();
			const proto = HTMLMediaElement.prototype;
			const real = Object.getOwnPropertyDescriptor(proto, 'volume');
			const play = proto.play;
			const pause = proto.pause;
			const apply = element => {
				if (!asked.has(element)) {
					asked.set(element, real.get.call(element));
				}
				real.set.call(element, asked.get(element) * factor);
			};
			const played = element => {
				for (const old of media) {
					if (old !== element && old.paused && !old.isConnected) {
						media.delete(old);
					}
				}
				media.delete(element);
				media.add(element);
				apply(element);
			};
			Object.defineProperty(proto, 'volume', {
				configurable: true,
				enumerable: true,
				get() {
					return asked.has(this) ? asked.get(this) : real.get.call(this);
				},
				set(value) {
					value = Number(value);
					if (value >= 0 && value <= 1) {
						asked.set(this, value);
						media.add(this);
						value *= factor;
					}
					real.set.call(this, value);
				}
			});
			proto.play = function () {
				played(this);
				return play.apply(this, arguments);
			};
			document.addEventListener('play', event => event.target instanceof HTMLMediaElement && played(event.target), true);
			// Sounds a page makes itself (games, some players) go through one more step before they are heard.
			const steps = new Map();
			const step = to => {
				if (!(to instanceof AudioDestinationNode) || !(to.context instanceof AudioContext)) {
					return to;
				}
				let gain = steps.get(to.context);
				if (!gain) {
					gain = to.context.createGain();
					gain.gain.value = factor;
					connect.call(gain, to);
					steps.set(to.context, gain);
				}
				return gain;
			};
			const connect = AudioNode.prototype.connect;
			const disconnect = AudioNode.prototype.disconnect;
			AudioNode.prototype.connect = function (to, ...rest) {
				const through = step(to);
				const out = connect.call(this, through, ...rest);
				return through === to ? out : to;
			};
			AudioNode.prototype.disconnect = function (to, ...rest) {
				return arguments.length === 0 ? disconnect.call(this) : disconnect.call(this, step(to), ...rest);
			};

			// ---- the video
			const video = () => {
				let best = null;
				let most = 0;
				for (const each of document.querySelectorAll('video')) {
					const box = each.getBoundingClientRect();
					// (Not previews in a list of videos, nor one scrolled away.)
					if (each.readyState > 0 && box.width >= innerWidth * 0.4 && box.height >= 60 && box.top > -3 && box.top < innerHeight && box.width * box.height > most) {
						best = each;
						most = box.width * box.height;
					}
				}
				return best;
			};
			const current = () => video() || [...media].filter(each => !each.ended || each.isConnected).pop();
			let watching = null;
			let last = '';
			const look = () => {
				const shown = video();
				const box = shown ? shown.getBoundingClientRect() : {x: 0, y: 0, width: 0, height: 0};
				const playing = current();
				const now = [box.x, box.y, box.width, box.height].map(each => Math.round(each * devicePixelRatio)).join(',')
					+ ',' + (playing ? playing.paused ? 2 : 1 : 0);
				if (now !== last) {
					last = now;
					say('media:' + now);
				}
			};
			const orders = {
				volume(value) {
					factor = value;
					media.forEach(apply);
					document.querySelectorAll('video, audio').forEach(apply);
					steps.forEach(gain => gain.gain.value = factor);
				},
				watch(on) {
					clearInterval(watching);
					if (on && window === window.top) {
						last = '';
						watching = setInterval(look, 250);
						look();
					}
				},
				play(on) {
					const element = current();
					if (element && element.paused === on) {
						if (on) {
							play.call(element)?.catch(() => {});
						} else {
							pause.call(element);
						}
					}
				}
			};
			Object.defineProperty(window, name, {value: (order, value) => orders[order](value)});
		})();
		""";

	private PageScript() {
	}

	/** The script, for a page that starts loading. */
	static String start(float volume) {
		return SCRIPT.replace("@NAME@", SAYS).replace("@VOLUME@", number(volume));
	}

	static String volume(float volume) {
		return order("volume", number(volume));
	}

	/** Starts or stops telling where the video is and whether something plays. */
	static String watch(boolean on) {
		return order("watch", String.valueOf(on));
	}

	/** Plays or pauses what the page plays. */
	static String play(boolean on) {
		return order("play", String.valueOf(on));
	}

	private static String order(String order, String value) {
		return "window['" + SAYS + "']?.('" + order + "'," + value + ")";
	}

	private static String number(float value) {
		return String.format(Locale.ROOT, "%.3f", value);
	}
}
