package com.owl2gendl.generator.support;

import java.util.function.Predicate;
import java.util.function.Supplier;

import com.owl2gendl.context.GenerationContext;
import com.owl2gendl.reasoning.TargetProfile;

/**
 * Retries a pool pick a bounded number of times looking for one the {@link com.owl2gendl.constraint.ConstraintTracker}
 * will allow, rather than forcing a known clash. Returns {@code null} if nothing eligible turns up within the
 * attempt budget, in which case the caller should skip that axiom instance rather than generate a clash.
 */
public final class ConstraintedPick {

	private static final int MAX_ATTEMPTS = 8;
	private static final int MAX_EL_ATTEMPTS = 2000;

	private ConstraintedPick() {
	}

	public static <T> T find(Supplier<T> candidateSupplier, Predicate<T> isAllowed) {
		for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
			T candidate = candidateSupplier.get();
			if (isAllowed.test(candidate)) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * Like {@link #find(Supplier, Predicate)}, but when targeting OWL 2 EL it keeps looking with
	 * {@code uniformSupplier} before giving up. EL's global restrictions rule out more candidates than DL's,
	 * so the short budget alone would skip many axioms that are still possible. DL runs keep the short budget.
	 */
	public static <T> T find(GenerationContext ctx, Supplier<T> candidateSupplier, Supplier<T> uniformSupplier,
			Predicate<T> isAllowed) {
		T found = find(candidateSupplier, isAllowed);
		if (found != null || ctx.targetProfile() != TargetProfile.EL) {
			return found;
		}
		for (int attempt = 0; attempt < MAX_EL_ATTEMPTS; attempt++) {
			T candidate = uniformSupplier.get();
			if (isAllowed.test(candidate)) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * Whether a generator should stop after a failed {@link #find(GenerationContext, Supplier, Supplier, Predicate)}
	 * instead of trying the next axiom. After the long EL search the next one would almost certainly fail too, and
	 * on a large request repeating it hundreds of times takes minutes.
	 */
	public static boolean searchedEnough(GenerationContext ctx) {
		return ctx.targetProfile() == TargetProfile.EL;
	}
}
