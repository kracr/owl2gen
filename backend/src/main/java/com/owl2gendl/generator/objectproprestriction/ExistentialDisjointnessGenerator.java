package com.owl2gendl.generator.objectproprestriction;

import java.util.ArrayList;
import java.util.List;

import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.springframework.stereotype.Component;

import com.owl2gendl.catalog.ConstructId;
import com.owl2gendl.context.GenerationContext;
import com.owl2gendl.generator.ConstructGenerator;
import com.owl2gendl.generator.support.ConstraintedPick;

/** {@code ∃property.Filler ⊑ ⊥} — nothing may be related to an instance of the filler by the property. */
@Component
public class ExistentialDisjointnessGenerator implements ConstructGenerator {

	@Override
	public ConstructId id() {
		return ConstructId.EXISTENTIAL_DISJOINTNESS;
	}

	@Override
	public List<OWLAxiom> generate(GenerationContext ctx, int count) {
		List<OWLAxiom> axioms = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			OWLObjectProperty property = ConstraintedPick.find(ctx,
					() -> ctx.pools().objectProperties().pick(ctx.random()),
					() -> ctx.pools().objectProperties().pickUniform(ctx.random()),
					p -> ctx.constraintTracker().canApply(id(), p));
			if (property == null) {
				if (ConstraintedPick.searchedEnough(ctx)) {
					break;
				}
				continue; // every recently-tried property is reflexive, which would force the filler to be empty
			}
			OWLClassExpression filler = ctx.nestingStrategy().buildClassFiller(ctx, 0);
			axioms.add(ctx.dataFactory().getOWLSubClassOfAxiom(
					ctx.dataFactory().getOWLObjectSomeValuesFrom(property, filler), ctx.dataFactory().getOWLNothing()));
			ctx.constraintTracker().recordApplied(id(), property);
		}
		return axioms;
	}
}
