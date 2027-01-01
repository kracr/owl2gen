package com.owl2gendl.orchestration;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDeclarationAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.owl2gendl.catalog.ConstructId;
import com.owl2gendl.context.GenerationContext;
import com.owl2gendl.generation.ConstructOrderPlanner;
import com.owl2gendl.generator.ConstructGeneratorRegistry;
import com.owl2gendl.orchestration.GenerationReport.Shortfall;
import com.owl2gendl.reasoning.BatchCheckOutcome;
import com.owl2gendl.reasoning.BatchDiagnosticService;
import com.owl2gendl.reasoning.TargetProfile;
import com.owl2gendl.reasoning.VerificationService;
import com.owl2gendl.topology.AttachmentStrategy;
import com.owl2gendl.topology.UniformRandomAttachment;

/**
 * Core generation loop: for each requested construct/count, ask the registry for its generator and add the
 * resulting axioms to the ontology.
 *
 * <p>Two modes:
 *
 * <p><b>Fast (default).</b> Every construct type's axioms get generated and added in one pass, no reasoning
 * until the caller's own (single, final) verification step. This is what every request has always done.
 *
 * <p><b>{@code strictConsistency}.</b> After each construct type's batch is added, a quick reasoner check
 * (see {@link VerificationService#checkConsistency}) confirms the ontology is still consistent. If not, the
 * batch is rolled back and that construct type is retried (a fresh call naturally draws different random
 * picks, no reseeding needed) up to {@code maxBatchRetryAttempts} times; if it still can't produce a
 * consistent batch, that construct type is dropped for this attempt and generation continues with the rest.
 * This exists because some inconsistencies are multi-hop logical entailments (through chains of
 * {@code EquivalentClasses}, {@code ObjectPropertyDomain}, existential restrictions, {@code DisjointClasses},
 * ...) that no local, per-axiom-pair syntactic rule can catch - only an actual reasoner can. Opt-in because
 * it trades real generation latency (up to one reasoner call per selected construct type) for a much higher
 * chance of a consistent result.
 *
 * <p>The per-batch timeout and retry count are deployment-level settings, not per-request ones — a fixed
 * budget that works for a modest construct selection can be too tight once a request leans on reasoner-heavy
 * constructs (property chains, cardinality restrictions). Rather than hardcode a single number that can't
 * suit every deployment, both are read from {@code application.yml} (or any Spring property source) with the
 * project's original values as defaults, so an operator can widen them - e.g. via an environment-specific
 * profile - without a code change or recompile.
 *
 * <p>Construct types are generated in the order produced by {@link ConstructOrderPlanner}, which defaults to
 * {@code requestedCounts}' own declaration order — an {@code EnumMap}, so it iterates in {@link ConstructId}
 * declaration order (itself chosen for the UI's construct catalogue, not for generation), exactly as every
 * request has always done. A deliberately reordered, dependency- and reasoner-fragility-aware sequence was
 * tried and measured against this one; it fixed the batch-ordering fairness issue it targeted but introduced
 * a worse regression of its own — reliable final-verification timeouts, at the largest tested request size,
 * for every topology that concentrates entity reuse (Chain, Balanced Tree, Preferential) — because isolating
 * reasoner-fragile constructs (property chains, cardinality restrictions) into early phases to protect their
 * own check left them present for every later check for the rest of generation, raising the cumulative
 * reasoning burden rather than lowering it. That attempt was reverted in favour of this simpler, already
 * load-bearing order; the underlying fairness issue remains a known, disclosed limitation rather than a
 * shipped fix. {@link ConstructOrderPlanner}'s other modes (category/random/custom) are exposed as an opt-in
 * control for a deployment or request to explore on its own construct mix, not as a claimed improvement.
 */
@Service
public class OntologyGenerationService {

	private static final int MAX_ROUNDS_WITHOUT_PROGRESS = 20;

	private final int maxBatchRetryAttempts;
	private final Duration intermediateCheckTimeout;

	private final ConstructGeneratorRegistry registry;
	private final VerificationService verificationService;
	private final BatchDiagnosticService diagnosticService;
	private final ConstructOrderPlanner orderPlanner;

	public OntologyGenerationService(ConstructGeneratorRegistry registry, VerificationService verificationService,
			BatchDiagnosticService diagnosticService, ConstructOrderPlanner orderPlanner,
			@Value("${owl2gendl.generation.max-batch-retry-attempts:3}") int maxBatchRetryAttempts,
			@Value("${owl2gendl.generation.intermediate-check-timeout-seconds:3}") long intermediateCheckTimeoutSeconds) {
		this.registry = registry;
		this.verificationService = verificationService;
		this.diagnosticService = diagnosticService;
		this.orderPlanner = orderPlanner;
		this.maxBatchRetryAttempts = maxBatchRetryAttempts;
		this.intermediateCheckTimeout = Duration.ofSeconds(intermediateCheckTimeoutSeconds);
	}

	/** Generates the requested axioms and reports whatever could not be delivered. */
	public GenerationReport generate(UUID jobId, GenerationContext ctx, Map<ConstructId, Integer> requestedCounts,
			boolean strictConsistency) {
		GenerationReport report = strictConsistency
				? generateWithConsistencyChecking(jobId, ctx, requestedCounts)
				: generateFast(ctx, requestedCounts);
		addMissingDeclarations(ctx);
		return report;
	}

	private GenerationReport generateFast(GenerationContext ctx, Map<ConstructId, Integer> requestedCounts) {
		Set<OWLAxiom> allAxioms = new HashSet<>();
		List<Shortfall> shortfalls = new ArrayList<>();
		for (ConstructId id : orderPlanner.order(requestedCounts, ctx.random(), ctx.targetProfile())) {
			checkElEligibility(ctx, id);
			int count = requestedCounts.get(id);
			Set<OWLAxiom> batch = generateBatch(ctx, id, count, allAxioms::contains);
			allAxioms.addAll(batch);
			recordShortfall(shortfalls, id, count, batch.size());
		}
		addAxioms(ctx, allAxioms);
		return new GenerationReport(Set.of(), shortfalls);
	}

	private GenerationReport generateWithConsistencyChecking(UUID jobId, GenerationContext ctx,
			Map<ConstructId, Integer> requestedCounts) {
		Set<ConstructId> dropped = new LinkedHashSet<>();
		List<Shortfall> shortfalls = new ArrayList<>();
		for (ConstructId id : orderPlanner.order(requestedCounts, ctx.random(), ctx.targetProfile())) {
			checkElEligibility(ctx, id);
			int count = requestedCounts.get(id);

			boolean accepted = false;
			for (int attempt = 0; attempt < maxBatchRetryAttempts; attempt++) {
				Set<OWLAxiom> batch = generateBatch(ctx, id, count, ctx.ontology()::containsAxiom);
				addAxioms(ctx, batch);
				BatchCheckOutcome outcome = verificationService.checkConsistencyWithFallback(ctx.ontology(), intermediateCheckTimeout);
				boolean isFinalAttempt = attempt == maxBatchRetryAttempts - 1;
				diagnosticService.recordIfNotable(jobId, id, attempt, !outcome.keepBatch() && isFinalAttempt, outcome, ctx.ontology());
				if (outcome.keepBatch()) {
					accepted = true;
					recordShortfall(shortfalls, id, count, batch.size());
					break;
				}
				removeAxioms(ctx, batch);
				ctx.constraintTracker().axiomsRemovedFrom(ctx.ontology());
			}
			if (!accepted) {
				dropped.add(id);
				recordShortfall(shortfalls, id, count, 0);
			}
		}
		return new GenerationReport(dropped, shortfalls);
	}

	/**
	 * One construct's axioms, without those already present. A generator can return fewer than asked for:
	 * it skips an axiom when it finds no valid choice, and the same axiom can be drawn twice. For an EL target
	 * the missing ones are asked for again until a few rounds in a row add nothing. If the topology's attachment
	 * strategy itself is the obstacle (Chain proposes the same entity every time, so ten domain axioms would
	 * collapse into one), those rounds pick entities uniformly instead. DL runs take the first result, so that a
	 * seed keeps producing the ontology it always has.
	 */
	private Set<OWLAxiom> generateBatch(GenerationContext ctx, ConstructId id, int count, Predicate<OWLAxiom> alreadyPresent) {
		Set<OWLAxiom> batch = new LinkedHashSet<>();
		addNew(batch, registry.get(id).generate(ctx, count), alreadyPresent);
		if (ctx.targetProfile() != TargetProfile.EL || batch.size() >= count) {
			return batch;
		}
		AttachmentStrategy topologyStrategy = ctx.pools().classes().attachmentStrategy();
		try {
			int roundsWithoutProgress = 0;
			while (batch.size() < count && roundsWithoutProgress < MAX_ROUNDS_WITHOUT_PROGRESS) {
				if (roundsWithoutProgress > 0) {
					ctx.pools().applyAttachmentStrategy(new UniformRandomAttachment());
				}
				List<OWLAxiom> more = registry.get(id).generate(ctx, count - batch.size());
				if (more.isEmpty() && roundsWithoutProgress > 0) {
					break; // no valid choice left at all, as opposed to drawing axioms that are already there
				}
				roundsWithoutProgress = addNew(batch, more, alreadyPresent) ? 0 : roundsWithoutProgress + 1;
			}
		} finally {
			ctx.pools().applyAttachmentStrategy(topologyStrategy);
		}
		return batch;
	}

	private boolean addNew(Set<OWLAxiom> batch, List<OWLAxiom> generated, Predicate<OWLAxiom> alreadyPresent) {
		int before = batch.size();
		generated.stream().filter(alreadyPresent.negate()).forEach(batch::add);
		return batch.size() > before;
	}

	private void recordShortfall(List<Shortfall> shortfalls, ConstructId id, int requested, int generated) {
		if (generated < requested) {
			shortfalls.add(new Shortfall(id, requested, generated));
		}
	}

	private void checkElEligibility(GenerationContext ctx, ConstructId id) {
		// Defense in depth: RequestValidator already rejects EL-ineligible constructs at request time, so
		// this should never trigger — but if it ever does, fail loudly rather than silently generate (or
		// silently drop) axioms that would break the profile guarantee this request promised.
		if (ctx.targetProfile() == TargetProfile.EL && !id.elEligible()) {
			throw new IllegalStateException(
					id + " is not EL-eligible but reached generation under an EL target profile "
							+ "— this should have been rejected by RequestValidator");
		}
	}

	private void addAxioms(GenerationContext ctx, Collection<OWLAxiom> axioms) {
		axioms.forEach(axiom -> ctx.ontologyManager().addAxiom(ctx.ontology(), axiom));
	}

	private void removeAxioms(GenerationContext ctx, Collection<OWLAxiom> axioms) {
		axioms.forEach(axiom -> ctx.ontologyManager().removeAxiom(ctx.ontology(), axiom));
	}

	/**
	 * Pool entities can get minted mid-generation (e.g. an attachment strategy expanding the class pool
	 * because every existing class was already at its reuse cap) without a generator ever emitting a
	 * declaration axiom for them. Left undeclared, such an entity round-trips inconsistently: OWL API's
	 * RDF/XML parser synthesizes an implicit declaration for it on reload, silently inflating the axiom
	 * count relative to what was actually generated. Sweeping the ontology's full signature here guarantees
	 * every generated ontology is declaration-complete regardless of which generator path created an entity
	 * or which of the two generation modes above produced it.
	 */
	private void addMissingDeclarations(GenerationContext ctx) {
		Set<OWLEntity> declared = new HashSet<>();
		for (OWLAxiom axiom : ctx.ontology().getAxioms()) {
			if (axiom instanceof OWLDeclarationAxiom declarationAxiom) {
				declared.add(declarationAxiom.getEntity());
			}
		}
		for (OWLEntity entity : ctx.ontology().getSignature()) {
			if (!declared.contains(entity)) {
				ctx.ontologyManager().addAxiom(ctx.ontology(), ctx.dataFactory().getOWLDeclarationAxiom(entity));
			}
		}
	}
}
