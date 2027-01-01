package com.owl2gendl.generator.objectproprestriction;

import java.util.ArrayList;
import java.util.List;

import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.springframework.stereotype.Component;

import com.owl2gendl.catalog.ConstructId;
import com.owl2gendl.context.GenerationContext;
import com.owl2gendl.generator.ConstructGenerator;

/**
 * {@code subject ≡ genus ⊓ ∃property.Filler} — the usual shape of definitions in biomedical ontologies. Like
 * {@code ObjectIntersectionOf}, it defines a new class each time, so definitions never clash.
 */
@Component
public class ExistentialDefinitionGenerator implements ConstructGenerator {

	@Override
	public ConstructId id() {
		return ConstructId.EXISTENTIAL_DEFINITION;
	}

	@Override
	public List<OWLAxiom> generate(GenerationContext ctx, int count) {
		List<OWLAxiom> axioms = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			OWLClass genus = ctx.pools().classes().pick(ctx.random());
			OWLObjectProperty property = ctx.pools().objectProperties().pick(ctx.random());
			OWLClassExpression filler = ctx.nestingStrategy().buildClassFiller(ctx, 0);
			OWLClassExpression definition = ctx.dataFactory().getOWLObjectIntersectionOf(genus,
					ctx.dataFactory().getOWLObjectSomeValuesFrom(property, filler));
			OWLClass subject = ctx.pools().classes().mintNew(); // last, so it can't occur in its own definition
			axioms.add(ctx.dataFactory().getOWLEquivalentClassesAxiom(subject, definition));
		}
		return axioms;
	}
}
