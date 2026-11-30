package de.simon.nomace;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Erkennt Maces (auch verschachtelt in Shulkerkisten, Bundles usw.)
 * und liefert bereinigte Kopien ohne Mace zurück.
 */
public final class MaceFilter {
	private MaceFilter() {
	}

	/** true, wenn der Stack selbst eine Mace ist oder irgendwo in sich eine enthält. */
	public static boolean containsMace(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		if (stack.is(Items.MACE)) {
			return true;
		}
		ItemContainerContents container = stack.get(DataComponents.CONTAINER);
		if (container != null && container.itemCopies().anyMatch(MaceFilter::containsMace)) {
			return true;
		}
		BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		return bundle != null && bundle.itemCopies().anyMatch(MaceFilter::containsMace);
	}

	/**
	 * Gibt eine Version des Stacks ohne Mace zurück.
	 * Eine Mace selbst wird zu {@link ItemStack#EMPTY}; Container-Items behalten
	 * ihren übrigen Inhalt. Stacks ohne Mace werden unverändert zurückgegeben.
	 */
	public static ItemStack sanitize(ItemStack stack) {
		if (!containsMace(stack)) {
			return stack;
		}
		if (stack.is(Items.MACE)) {
			return ItemStack.EMPTY;
		}
		ItemStack copy = stack.copy();
		ItemContainerContents container = copy.get(DataComponents.CONTAINER);
		if (container != null) {
			// Slot-Positionen bleiben erhalten (Mace -> leerer Slot)
			copy.set(DataComponents.CONTAINER, container.copyWithContents(
					container.itemCopies().map(MaceFilter::sanitize)));
		}
		BundleContents bundle = copy.get(DataComponents.BUNDLE_CONTENTS);
		if (bundle != null) {
			copy.set(DataComponents.BUNDLE_CONTENTS, bundle.copyWithContents(
					bundle.itemCopies().map(MaceFilter::sanitize).filter(s -> !s.isEmpty())));
		}
		return copy;
	}

	/** Bereinigt alle Slots eines Containers. Gibt die Anzahl geänderter Slots zurück. */
	public static int sanitizeContainer(Container container) {
		int changed = 0;
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack stack = container.getItem(i);
			if (containsMace(stack)) {
				container.setItem(i, sanitize(stack));
				changed++;
			}
		}
		if (changed > 0) {
			container.setChanged();
		}
		return changed;
	}
}
