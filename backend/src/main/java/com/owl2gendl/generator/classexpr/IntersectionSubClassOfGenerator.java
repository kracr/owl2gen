package com.owl2gendl.generator.classexpr;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.springframework.stereotype.Component;

import com.owl2gendl.catalog.ConstructId;
import com.owl2gendl.context.GenerationContext;
import com.owl2gendl.generator.ConstructGenerator;
import com.owl2gendl.generator.support.ConstraintedPick;

/** {@code operandA ⊓ operandB ⊑ superclass}, where the superclass is not one of the operands (that would be a tautology). */
@Component
public class IntersectionSubClassOfGenerator implements ConstructGenerator {

	@Override
	public ConstructId id() {
		return ConstructId.INTERSECTION_SUB_CLASS_OF;
	}

	@Override
	public List<OWLAxiom> generate(GenerationContext ctx, int count) {
		List<OWLAxiom> axioms = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			OWLClassExpression a = ctx.nestingStrategy().buildClassFiller(ctx, 0);
			OWLClassExpression b = ctx.nestingStrategy().buildDistinctClassFiller(ctx, 0, a);
			OWLClassExpression intersection = ctx.dataFactory().getOWLObjectIntersectionOf(a, b);
			Set<OWLClassExpression> conjuncts = intersection.asConjunctSet();
			OWLClass superclass = ConstraintedPick.find(
					() -> ctx.pools().classes().pick(ctx.random()),
					c -> !conjuncts.contains(c));
			axioms.add(ctx.dataFactory().getOWLSubClassOfAxiom(intersection,
					superclass != null ? superclass : ctx.pools().classes().mintNew()));
		}
		return axioms;
	}
}
