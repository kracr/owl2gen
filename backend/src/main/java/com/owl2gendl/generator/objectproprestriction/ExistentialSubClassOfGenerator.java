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

/** {@code ∃property.Filler ⊑ superclass} — the existential restriction on the left-hand side. */
@Component
public class ExistentialSubClassOfGenerator implements ConstructGenerator {

	@Override
	public ConstructId id() {
		return ConstructId.EXISTENTIAL_SUB_CLASS_OF;
	}

	@Override
	public List<OWLAxiom> generate(GenerationContext ctx, int count) {
		List<OWLAxiom> axioms = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			OWLObjectProperty property = ctx.pools().objectProperties().pick(ctx.random());
			OWLClassExpression filler = ctx.nestingStrategy().buildClassFiller(ctx, 0);
			OWLClassExpression restriction = ctx.dataFactory().getOWLObjectSomeValuesFrom(property, filler);
			OWLClass superclass = ctx.pools().classes().pick(ctx.random());
			axioms.add(ctx.dataFactory().getOWLSubClassOfAxiom(restriction, superclass));
		}
		return axioms;
	}
}
