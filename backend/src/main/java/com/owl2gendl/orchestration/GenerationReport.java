package com.owl2gendl.orchestration;

import java.util.List;
import java.util.Set;

import com.owl2gendl.catalog.ConstructId;

/**
 * What a generation run could not deliver.
 *
 * @param dropped construct types left out completely because no consistent batch could be produced for them
 *                (always empty unless {@code strictConsistency} is on)
 * @param shortfalls every construct type that ended up with fewer axioms than requested, including the
 *                   dropped ones
 */
public record GenerationReport(Set<ConstructId> dropped, List<Shortfall> shortfalls) {

	/** {@code generated} counts distinct axioms: an axiom drawn twice is in the ontology only once. */
	public record Shortfall(ConstructId construct, int requested, int generated) {
	}
}
