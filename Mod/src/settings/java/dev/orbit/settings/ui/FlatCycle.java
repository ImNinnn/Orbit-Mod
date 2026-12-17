package dev.orbit.settings.ui;

import dev.orbit.settings.impl.UiCompat;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * A flat button showing "Name: value" (or only the value, with an empty name) that opens the list of values when clicked, or flips between
 * them when there are only two.
 */
public final class FlatCycle {
	private FlatCycle() {
	}

	public static <T> FlatButton of(int x, int y, int width, int height, Component name, List<T> values, T current, Function<T, Component> label,
		Function<T, Component> tooltip, Consumer<T> onChange) {
		Object[] value = {current};
		Consumer<FlatButton> step = b -> {
			@SuppressWarnings("unchecked")
			int at = values.indexOf((T) value[0]);
			IntConsumer pick = index -> {
				T next = values.get(index);
				value[0] = next;
				b.setMessage(text(name, label.apply(next)));
				if (tooltip != null) {
					b.setTooltip(Tooltip.create(tooltip.apply(next)));
				}
				onChange.accept(next);
			};
			if (values.size() > 2 && UiCompat.screen() instanceof OrbitBaseScreen screen) {
				screen.openDropdown(b.getX(), b.getY(), b.getWidth(), b.getHeight(), values.stream().map(label).toList(), at,
					tooltip == null ? null : index -> tooltip.apply(values.get(index)), pick);
			} else {
				pick.accept((at + 1) % values.size());
			}
		};
		FlatButton button = new FlatButton(x, y, width, height, text(name, label.apply(current)), null, FlatButton.Style.SECONDARY, step);
		if (values.size() > 2) {
			button.opensList();
		}
		if (tooltip != null) {
			button.setTooltip(Tooltip.create(tooltip.apply(current)));
		}
		return button;
	}

	public static FlatButton onOff(int x, int y, int width, int height, Component name, boolean current, Component tooltip, Consumer<Boolean> onChange) {
		FlatButton button = of(x, y, width, height, name, List.of(false, true), current, v -> v ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF, null, onChange);
		button.setTooltip(Tooltip.create(tooltip));
		return button;
	}

	/** "Name: value", or only the value without a name (for columns that have a header). */
	private static Component text(Component name, Component value) {
		if (name.getString().isEmpty()) {
			return value;
		}
		return Component.empty().append(name).append(": ").append(value);
	}
}
