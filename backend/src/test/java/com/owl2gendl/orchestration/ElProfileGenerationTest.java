package com.owl2gendl.orchestration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.ClassExpressionType;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom;
import org.semanticweb.owlapi.model.OWLObjectOneOf;
import org.semanticweb.owlapi.model.OWLObjectSomeValuesFrom;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.profiles.OWL2ELProfile;
import org.semanticweb.owlapi.profiles.OWLProfileReport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.owl2gendl.api.dto.EntityCountsDto;
import com.owl2gendl.catalog.ConstructId;
import com.owl2gendl.context.GenerationContext;
import com.owl2gendl.context.GenerationContextFactory;
import com.owl2gendl.reasoning.TargetProfile;
import com.owl2gendl.topology.TopologyConfig;
import com.owl2gendl.topology.TopologyVariant;

/**
 * End-to-end checks of EL-targeted generation on the live in-memory {@code ctx.ontology()}: the output is in
 * OWL 2 EL whatever is combined, the EL-specific axiom forms have the right shape, and missing axioms are
 * reported. {@code ConstructProfileEligibilityTest} covers each construct in isolation, which doesn't catch
 * interactions between constructs, entity reuse, and nesting.
 */
@SpringBootTest
class ElProfileGenerationTest {

	private static final EntityCountsDto ENTITIES = new EntityCountsDto(20, 5, 2, 5);

	@Autowired
	private GenerationContextFactory contextFactory;
	@Autowired
	private EntityProvisioningService provisioningService;
	@Autowired
	private OntologyGenerationService generationService;

	private GenerationReport lastReport;

	private GenerationContext generate(long seed, TopologyConfig config, EntityCountsDto entities,
			Map<ConstructId, Integer> requested) {
		GenerationContext ctx = contextFactory.create(seed, config, TargetProfile.EL);
		provisioningService.seed(ctx, entities);
		lastReport = generationService.generate(UUID.randomUUID(), ctx, requested, false);
		return ctx;
	}

	private static TopologyConfig config(TopologyVariant variant, double nestingProbability) {
		return new TopologyConfig(variant, 4, 3, 3, nestingProbability);
	}

	/**
	 * Few entities and many constructs make range/chain and simplicity conflicts likely: before these were
	 * tracked, most ontologies generated from requests like these were outside EL.
	 */
	@ParameterizedTest
	@CsvSource({"6, 3, 12", "12, 5, 10", "40, 25, 15"})
	void anyMixOfElConstructsStaysInsideEl(int classes, int objectProperties, int maxCount) {
		for (long seed = 0; seed < 120; seed++) {
			Random random = new Random(seed);
			Map<ConstructId, Integer> requested = new EnumMap<>(ConstructId.class);
			for (ConstructId id : ConstructId.values()) {
				if (id.elEligible() && random.nextInt(3) > 0) {
					requested.put(id, 1 + random.nextInt(maxCount));
				}
			}
			TopologyVariant variant = TopologyVariant.values()[(int) (seed % TopologyVariant.values().length)];
			GenerationContext ctx = generate(seed, config(variant, 0.4), new EntityCountsDto(classes, objectProperties, 4, 8), requested);

			OWLProfileReport report = new OWL2ELProfile().checkOntology(ctx.ontology());
			long currentSeed = seed;
			assertTrue(report.isInProfile(), () -> "seed " + currentSeed + ": " + report.getViolations());
		}
	}

	@ParameterizedTest
	@EnumSource(TopologyVariant.class)
	void everyTopologyDeliversTheRequestedNumberOfAxioms(TopologyVariant variant) {
		Map<ConstructId, Integer> requested = Map.of(ConstructId.SUB_CLASS_OF, 15, ConstructId.OBJECT_PROPERTY_DOMAIN, 10,
				ConstructId.EXISTENTIAL_SUB_CLASS_OF, 10, ConstructId.EXISTENTIAL_TO_THING, 10);
		GenerationContext ctx = generate(3L, config(variant, 0.0), ENTITIES, requested);

		assertEquals(List.of(), lastReport.shortfalls());
		assertEquals(35, ctx.ontology().getAxiomCount(AxiomType.SUBCLASS_OF));
		assertEquals(10, ctx.ontology().getAxiomCount(AxiomType.OBJECT_PROPERTY_DOMAIN));
	}

	@Test
	void chainsAndSubPropertiesAreNotCrowdedOutByPropertyEquivalences() {
		Map<ConstructId, Integer> requested = Map.of(ConstructId.EQUIVALENT_OBJECT_PROPERTY, 10,
				ConstructId.PROPERTY_CHAIN_AXIOM, 5, ConstructId.SUB_OBJECT_PROPERTY_OF, 5);
		GenerationContext ctx = generate(1L, config(TopologyVariant.UNIFORM_RANDOM, 0.0), new EntityCountsDto(5, 6, 0, 0), requested);

		assertEquals(5, ctx.ontology().getAxiomCount(AxiomType.SUB_PROPERTY_CHAIN_OF));
		assertEquals(5, ctx.ontology().getAxiomCount(AxiomType.SUB_OBJECT_PROPERTY));
	}

	@Test
	void axiomsThatCannotBeGeneratedAreReported() {
		// Two properties can only give two different transitivity axioms.
		GenerationContext ctx = generate(1L, config(TopologyVariant.UNIFORM_RANDOM, 0.0), new EntityCountsDto(5, 2, 0, 0),
				Map.of(ConstructId.TRANSITIVE_PROPERTY, 5, ConstructId.SUB_CLASS_OF, 3));

		assertEquals(2, ctx.ontology().getAxiomCount(AxiomType.TRANSITIVE_OBJECT_PROPERTY));
		assertEquals(List.of(new GenerationReport.Shortfall(ConstructId.TRANSITIVE_PROPERTY, 5, 2)), lastReport.shortfalls());
	}

	@Test
	void existentialsAreGeneratedOnTheLeftHandSide() {
		for (OWLSubClassOfAxiom axiom : subClassAxioms(ConstructId.EXISTENTIAL_SUB_CLASS_OF)) {
			assertEquals(ClassExpressionType.OBJECT_SOME_VALUES_FROM, axiom.getSubClass().getClassExpressionType());
			assertEquals(ClassExpressionType.OWL_CLASS, axiom.getSuperClass().getClassExpressionType());
		}
	}

	@Test
	void intersectionSubClassAxiomsAreNotTautologies() {
		for (OWLSubClassOfAxiom axiom : subClassAxioms(ConstructId.INTERSECTION_SUB_CLASS_OF)) {
			assertEquals(ClassExpressionType.OBJECT_INTERSECTION_OF, axiom.getSubClass().getClassExpressionType());
			assertFalse(axiom.getSubClass().asConjunctSet().contains(axiom.getSuperClass()), axiom::toString);
		}
	}

	@Test
	void topAndBottomAppearExplicitly() {
		for (OWLSubClassOfAxiom axiom : subClassAxioms(ConstructId.EXISTENTIAL_TO_THING)) {
			assertTrue(((OWLObjectSomeValuesFrom) axiom.getSuperClass()).getFiller().isOWLThing(), axiom::toString);
		}
		for (OWLSubClassOfAxiom axiom : subClassAxioms(ConstructId.EXISTENTIAL_DISJOINTNESS)) {
			assertEquals(ClassExpressionType.OBJECT_SOME_VALUES_FROM, axiom.getSubClass().getClassExpressionType());
			assertTrue(axiom.getSuperClass().isOWLNothing(), axiom::toString);
		}
	}

	private List<OWLSubClassOfAxiom> subClassAxioms(ConstructId construct) {
		GenerationContext ctx = generate(5L, config(TopologyVariant.UNIFORM_RANDOM, 0.5), ENTITIES, Map.of(construct, 20));
		List<OWLSubClassOfAxiom> axioms = List.copyOf(ctx.ontology().getAxioms(AxiomType.SUBCLASS_OF));
		assertEquals(20, axioms.size());
		return axioms;
	}

	@Test
	void definitionsCombineAClassWithAnExistential() {
		GenerationContext ctx = generate(5L, config(TopologyVariant.UNIFORM_RANDOM, 0.5), ENTITIES,
				Map.of(ConstructId.EXISTENTIAL_DEFINITION, 20));
		assertEquals(20, ctx.ontology().getAxiomCount(AxiomType.EQUIVALENT_CLASSES));
		for (OWLEquivalentClassesAxiom axiom : ctx.ontology().getAxioms(AxiomType.EQUIVALENT_CLASSES)) {
			OWLClassExpression subject = axiom.getNamedClasses().iterator().next();
			OWLClassExpression definition = axiom.getClassExpressionsMinus(subject).iterator().next();
			assertEquals(2, definition.asConjunctSet().size());
			assertEquals(1, definition.asConjunctSet().stream().filter(OWLObjectSomeValuesFrom.class::isInstance).count());
			assertFalse(definition.containsEntityInSignature(subject.asOWLClass()), axiom::toString);
		}
	}

	@Test
	void nominalsHaveOneIndividual() {
		GenerationContext ctx = generate(5L, config(TopologyVariant.UNIFORM_RANDOM, 0.0), ENTITIES, Map.of(ConstructId.OBJECT_ONE_OF, 10));
		List<OWLObjectOneOf> nominals = nestedExpressions(ctx).filter(OWLObjectOneOf.class::isInstance).map(OWLObjectOneOf.class::cast).toList();
		assertEquals(10, nominals.size());
		assertTrue(nominals.stream().allMatch(nominal -> nominal.getIndividuals().size() == 1));
	}

	@Test
	void existentialsAreNestedOnlyWhenTheRequestHasObjectProperties() {
		TopologyConfig alwaysNest = config(TopologyVariant.UNIFORM_RANDOM, 1.0);
		GenerationContext withProperties = generate(5L, alwaysNest, ENTITIES, Map.of(ConstructId.OBJECT_SOME_VALUES_FROM, 20));
		assertTrue(nestedExpressions(withProperties).anyMatch(e -> e instanceof OWLObjectSomeValuesFrom outer
				&& outer.getFiller() instanceof OWLObjectSomeValuesFrom));

		GenerationContext withoutProperties = generate(5L, alwaysNest, new EntityCountsDto(20, 0, 0, 0),
				Map.of(ConstructId.OBJECT_INTERSECTION_OF, 20));
		assertTrue(withoutProperties.ontology().getObjectPropertiesInSignature().isEmpty());
	}

	private static Stream<OWLClassExpression> nestedExpressions(GenerationContext ctx) {
		return ctx.ontology().getAxioms().stream().flatMap(axiom -> axiom.getNestedClassExpressions().stream());
	}
}
