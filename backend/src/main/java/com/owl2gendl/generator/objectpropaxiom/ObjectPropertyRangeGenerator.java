package com.owl2gendl.generator.objectpropaxiom;

import java.util.ArrayList;
import java.util.List;

import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.springframework.stereotype.Component;

import com.owl2gendl.catalog.ConstructId;
import com.owl2gendl.context.GenerationContext;
import com.owl2gendl.generator.ConstructGenerator;
import com.owl2gendl.generator.support.ConstraintedPick;

@Component
public class ObjectPropertyRangeGenerator implements ConstructGenerator {

	@Override
	public ConstructId id() {
		return ConstructId.OBJECT_PROPERTY_RANGE;
	}

	@Override
	public List<OWLAxiom> generate(GenerationContext ctx, int count) {
		List<OWLAxiom> axioms = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			RangeChoice choice = ConstraintedPick.find(ctx,
					() -> new RangeChoice(ctx.pools().objectProperties().pick(ctx.random()), ctx.pools().classes().pick(ctx.random())),
					() -> new RangeChoice(ctx.pools().objectProperties().pickUniform(ctx.random()), ctx.pools().classes().pickUniform(ctx.random())),
					c -> ctx.constraintTracker().canDeclareRange(c.property(), c.range()));
			if (choice == null) {
				if (ConstraintedPick.searchedEnough(ctx)) {
					break;
				}
				continue; // every recently-tried range would break OWL 2 EL's rule on ranges and property chains
			}
			axioms.add(ctx.dataFactory().getOWLObjectPropertyRangeAxiom(choice.property(), choice.range()));
			ctx.constraintTracker().recordRange(choice.property(), choice.range());
		}
		return axioms;
	}

	private record RangeChoice(OWLObjectProperty property, OWLClass range) {
	}
}
