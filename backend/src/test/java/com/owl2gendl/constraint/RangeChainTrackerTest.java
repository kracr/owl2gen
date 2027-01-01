package com.owl2gendl.constraint;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;

/** The chain in every test is {@code first ∘ last ⊑ whole}. */
class RangeChainTrackerTest {

	private final OWLDataFactory factory = OWLManager.getOWLDataFactory();
	private final OWLClass range = factory.getOWLClass(IRI.create("urn:C"));
	private final OWLObjectProperty first = property("first");
	private final OWLObjectProperty last = property("last");
	private final OWLObjectProperty whole = property("whole");
	private final OWLObjectProperty above = property("above");
	private final RangeChainTracker tracker = new RangeChainTracker();

	private OWLObjectProperty property(String name) {
		return factory.getOWLObjectProperty(IRI.create("urn:" + name));
	}

	@Test
	void aChainNeedsItsLastPropertyToHaveTheRangesOfTheSuperProperty() {
		tracker.recordRange(whole, range);
		assertFalse(tracker.canAddChain(first, last, whole));

		tracker.recordRange(last, range);
		assertTrue(tracker.canAddChain(first, last, whole));
	}

	@Test
	void aRangeCannotBeAddedAboveAnExistingChainUnlessTheLastPropertyHasIt() {
		tracker.recordChain(first, last, whole);
		assertFalse(tracker.canAddRange(whole, range));
		assertTrue(tracker.canAddRange(last, range));

		tracker.recordRange(last, range);
		assertTrue(tracker.canAddRange(whole, range));
	}

	@Test
	void rangesInheritedFromASuperPropertyCount() {
		tracker.recordSubProperty(whole, above);
		tracker.recordChain(first, last, whole);
		assertFalse(tracker.canAddRange(above, range));
	}

	@Test
	void aSubPropertyOrEquivalenceAxiomCannotImportARangeIntoAnExistingChain() {
		tracker.recordChain(first, last, whole);
		tracker.recordRange(above, range);
		assertFalse(tracker.canAddSubProperty(whole, above));
		assertFalse(tracker.canAddEquivalence(above, whole));

		tracker.recordRange(last, range);
		assertTrue(tracker.canAddSubProperty(whole, above));
		assertTrue(tracker.canAddEquivalence(above, whole));
	}

	@Test
	void rebuildForgetsARangeThatWasRolledBack() throws Exception {
		tracker.recordRange(whole, range);
		tracker.recordRange(last, range);
		assertTrue(tracker.canAddChain(first, last, whole));

		OWLOntology withoutTheRangeOfLast = OWLManager.createOWLOntologyManager().createOntology();
		withoutTheRangeOfLast.getOWLOntologyManager().addAxiom(withoutTheRangeOfLast, factory.getOWLObjectPropertyRangeAxiom(whole, range));
		tracker.rebuild(withoutTheRangeOfLast);
		assertFalse(tracker.canAddChain(first, last, whole));
	}

	@Test
	void rebuildKeepsChains() throws Exception {
		OWLOntology ontology = OWLManager.createOWLOntologyManager().createOntology();
		ontology.getOWLOntologyManager().addAxiom(ontology, factory.getOWLSubPropertyChainOfAxiom(List.of(first, last), whole));
		tracker.rebuild(ontology);
		assertFalse(tracker.canAddRange(whole, range));
	}
}
