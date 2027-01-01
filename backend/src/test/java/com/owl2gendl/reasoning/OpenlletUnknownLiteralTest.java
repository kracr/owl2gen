package com.owl2gendl.reasoning;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.io.StringDocumentSource;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.reasoner.OWLReasoner;

import openllet.owlapi.OpenlletReasonerFactory;

/**
 * Guards the behaviour of the patched Openllet build (see {@code backend/openllet/joincondition-npe.patch}).
 * Stock 2.6.5 throws a NullPointerException on the first ontology; {@code 2.6.5-owl2gendl-patch1} wrongly
 * calls it inconsistent, because it treats two unknown data values as equal.
 */
class OpenlletUnknownLiteralTest {

	// Reduced from a generated EL ontology. The Class1 key makes individual1 and individual3 the same. The
	// Class11 key could then also merge individual8 with them, but only if their dataProperty3 values were
	// known to be equal. The names matter: Openllet's processing order, and so the bug, depends on them.
	private static final String ONTOLOGY = """
			Prefix(:=<http://owl2gendl.com/generated#>)
			Prefix(xsd:=<http://www.w3.org/2001/XMLSchema#>)
			Ontology(
			  SubClassOf(:Class11 :Class1)
			  SubClassOf(:Class1 DataSomeValuesFrom(:dataProperty3 xsd:string))
			  SubClassOf(:Class4 DataHasValue(:dataProperty1 "value859981"))
			  SubObjectPropertyOf(ObjectPropertyChain(:objectProperty4 :objectProperty4) :objectProperty5)
			  HasKey(:Class1 (:objectProperty5) (:dataProperty1))
			  HasKey(:Class11 (:objectProperty4) (:dataProperty3))
			  ClassAssertion(:Class11 :individual1)
			  ClassAssertion(:Class11 :individual3)
			  ClassAssertion(:Class11 :individual8)
			  ClassAssertion(:Class4 :individual1)
			  ClassAssertion(:Class4 :individual3)
			  ObjectPropertyAssertion(:objectProperty5 :individual3 :individual5)
			  ObjectPropertyAssertion(:objectProperty4 :individual3 :individual5)
			  ObjectPropertyAssertion(:objectProperty4 :individual8 :individual3)
			  ObjectPropertyAssertion(:objectProperty4 :individual1 :individual3)
			  DifferentIndividuals(:individual3 :individual8)
			  %s
			)
			""";

	@Test
	void twoUnknownValuesAreNotTreatedAsEqual() throws OWLOntologyCreationException {
		assertEquals(true, isConsistent(""));
	}

	@Test
	void twoKnownEqualValuesStillTriggerTheKey() throws OWLOntologyCreationException {
		assertEquals(false, isConsistent("DataPropertyAssertion(:dataProperty3 :individual3 \"k\") "
				+ "DataPropertyAssertion(:dataProperty3 :individual8 \"k\")"));
	}

	private static boolean isConsistent(String extraAxioms) throws OWLOntologyCreationException {
		OWLOntology ontology = OWLManager.createOWLOntologyManager()
				.loadOntologyFromOntologyDocument(new StringDocumentSource(ONTOLOGY.formatted(extraAxioms)));
		OWLReasoner reasoner = OpenlletReasonerFactory.getInstance().createReasoner(ontology);
		try {
			return reasoner.isConsistent();
		} finally {
			reasoner.dispose();
		}
	}
}
