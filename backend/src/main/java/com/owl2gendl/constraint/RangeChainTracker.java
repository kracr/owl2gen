package com.owl2gendl.constraint;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLObjectPropertyExpression;
import org.semanticweb.owlapi.model.OWLOntology;

/**
 * Enforces the OWL 2 EL restriction on combining property ranges with property chains (OWL 2 Profiles,
 * section 2.2.6): for every chain {@code r1 ∘ ... ∘ rn ⊑ s}, each range imposed on {@code s} must also be
 * imposed on {@code rn}. A range is imposed on a property if it is asserted for that property or for any
 * property above it in the sub-property/equivalence hierarchy.
 *
 * <p>This asks for slightly more than the specification, because OWL API's {@code OWL2ELProfile} checker does,
 * and an ontology that common OWL tools report as outside EL would be no use as an EL benchmark:
 * <ul>
 * <li>{@code rn} must have the range asserted directly, not only inherited.
 * <li>A chain's properties count as sub-properties of its super-property. This is a side effect in OWL API
 * 5.5.0: {@code OWLObjectPropertyManager.getPropertyPartialOrdering()} adds the chain edges to the sets that the
 * property hierarchy uses as well.
 * </ul>
 *
 * <p>The restriction can be broken from four sides (a new range, a new chain, a new sub-property axiom, a new
 * equivalence), so each has its own check and the order in which constructs are generated does not matter.
 */
class RangeChainTracker {

	private final Map<OWLObjectProperty, Set<OWLObjectProperty>> supers = new HashMap<>();
	private final Map<OWLObjectProperty, Set<OWLObjectProperty>> subs = new HashMap<>();
	private final Map<OWLObjectProperty, Set<OWLClassExpression>> ranges = new HashMap<>();
	/** Chain super-property to the last properties of its chains. */
	private final Map<OWLObjectProperty, Set<OWLObjectProperty>> lastFactors = new HashMap<>();

	boolean canAddRange(OWLObjectProperty property, OWLClassExpression range) {
		for (OWLObjectProperty superProperty : reachable(Set.of(property), subs)) {
			for (OWLObjectProperty last : lastFactors.getOrDefault(superProperty, Set.of())) {
				if (!last.equals(property) && !assertedRanges(last).contains(range)) {
					return false;
				}
			}
		}
		return true;
	}

	void recordRange(OWLObjectProperty property, OWLClassExpression range) {
		ranges.computeIfAbsent(property, key -> new HashSet<>()).add(range);
	}

	boolean canAddChain(OWLObjectProperty first, OWLObjectProperty last, OWLObjectProperty superProperty) {
		Set<OWLClassExpression> imposed = imposedRanges(superProperty);
		return assertedRanges(last).containsAll(imposed) && canImpose(imposed, reachable(List.of(first, last), subs));
	}

	void recordChain(OWLObjectProperty first, OWLObjectProperty last, OWLObjectProperty superProperty) {
		recordSubProperty(first, superProperty);
		recordSubProperty(last, superProperty);
		lastFactors.computeIfAbsent(superProperty, key -> new HashSet<>()).add(last);
	}

	boolean canAddSubProperty(OWLObjectProperty sub, OWLObjectProperty superProperty) {
		return canImpose(imposedRanges(superProperty), reachable(Set.of(sub), subs));
	}

	void recordSubProperty(OWLObjectProperty sub, OWLObjectProperty superProperty) {
		supers.computeIfAbsent(sub, key -> new HashSet<>()).add(superProperty);
		subs.computeIfAbsent(superProperty, key -> new HashSet<>()).add(sub);
	}

	boolean canAddEquivalence(OWLObjectProperty a, OWLObjectProperty b) {
		Set<OWLClassExpression> imposed = imposedRanges(a);
		imposed.addAll(imposedRanges(b));
		return canImpose(imposed, reachable(List.of(a, b), subs));
	}

	void recordEquivalence(OWLObjectProperty a, OWLObjectProperty b) {
		recordSubProperty(a, b);
		recordSubProperty(b, a);
	}

	/** Forgets everything and starts again from what {@code ontology} contains, after axioms were removed from it. */
	void rebuild(OWLOntology ontology) {
		supers.clear();
		subs.clear();
		ranges.clear();
		lastFactors.clear();
		ontology.getAxioms(AxiomType.OBJECT_PROPERTY_RANGE).forEach(a -> recordRange(named(a.getProperty()), a.getRange()));
		ontology.getAxioms(AxiomType.SUB_OBJECT_PROPERTY)
				.forEach(a -> recordSubProperty(named(a.getSubProperty()), named(a.getSuperProperty())));
		ontology.getAxioms(AxiomType.EQUIVALENT_OBJECT_PROPERTIES).forEach(axiom -> {
			var members = axiom.getProperties().stream().map(RangeChainTracker::named).toList();
			for (int i = 1; i < members.size(); i++) {
				recordEquivalence(members.get(0), members.get(i));
			}
		});
		ontology.getAxioms(AxiomType.SUB_PROPERTY_CHAIN_OF).forEach(
				a -> recordChain(named(a.getPropertyChain().get(0)), named(a.getPropertyChain().get(1)), named(a.getSuperProperty())));
	}

	private static OWLObjectProperty named(OWLObjectPropertyExpression expression) {
		return expression.asOWLObjectProperty(); // EL has no inverse properties
	}

	/** True if every property in {@code affected} can gain {@code newRanges} without breaking an existing chain. */
	private boolean canImpose(Set<OWLClassExpression> newRanges, Set<OWLObjectProperty> affected) {
		if (newRanges.isEmpty()) {
			return true;
		}
		for (OWLObjectProperty superProperty : affected) {
			for (OWLObjectProperty last : lastFactors.getOrDefault(superProperty, Set.of())) {
				if (!assertedRanges(last).containsAll(newRanges)) {
					return false;
				}
			}
		}
		return true;
	}

	private Set<OWLClassExpression> assertedRanges(OWLObjectProperty property) {
		return ranges.getOrDefault(property, Set.of());
	}

	private Set<OWLClassExpression> imposedRanges(OWLObjectProperty property) {
		Set<OWLClassExpression> imposed = new HashSet<>();
		for (OWLObjectProperty ancestor : reachable(Set.of(property), supers)) {
			imposed.addAll(assertedRanges(ancestor));
		}
		return imposed;
	}

	private static Set<OWLObjectProperty> reachable(Collection<OWLObjectProperty> start,
			Map<OWLObjectProperty, Set<OWLObjectProperty>> edges) {
		Set<OWLObjectProperty> visited = new HashSet<>();
		Deque<OWLObjectProperty> queue = new ArrayDeque<>(start);
		while (!queue.isEmpty()) {
			OWLObjectProperty current = queue.poll();
			if (visited.add(current)) {
				queue.addAll(edges.getOrDefault(current, Set.of()));
			}
		}
		return visited;
	}
}
