package com.owl2gendl.job;

import java.util.List;

import org.semanticweb.owlapi.model.OWLOntology;

import com.owl2gendl.metrics.MetricsReport;
import com.owl2gendl.orchestration.GenerationReport;
import com.owl2gendl.reasoning.VerificationResult;
import com.owl2gendl.topology.TopologyVariant;

/** Mutable per-variant run state, updated in place by {@code GenerationJobRunner} as work completes. */
public class VariantOutcome {

	private final TopologyVariant variant;
	private volatile RunStatus status = RunStatus.PENDING;
	private volatile OWLOntology ontology;
	private volatile VerificationResult verification;
	private volatile MetricsReport metrics;
	private volatile List<GenerationReport.Shortfall> shortfalls = List.of();
	private volatile String errorMessage;

	public VariantOutcome(TopologyVariant variant) {
		this.variant = variant;
	}

	public TopologyVariant variant() {
		return variant;
	}

	public RunStatus status() {
		return status;
	}

	public void markRunning() {
		this.status = RunStatus.RUNNING;
	}

	public void markCompleted(OWLOntology ontology, VerificationResult verification, MetricsReport metrics,
			List<GenerationReport.Shortfall> shortfalls) {
		this.ontology = ontology;
		this.verification = verification;
		this.metrics = metrics;
		this.shortfalls = shortfalls;
		this.status = RunStatus.COMPLETED;
	}

	public void markFailed(String errorMessage) {
		this.errorMessage = errorMessage;
		this.status = RunStatus.FAILED;
	}

	public OWLOntology ontology() {
		return ontology;
	}

	public VerificationResult verification() {
		return verification;
	}

	public MetricsReport metrics() {
		return metrics;
	}

	/** Constructs that ended up with fewer axioms than requested. */
	public List<GenerationReport.Shortfall> shortfalls() {
		return shortfalls;
	}

	public String errorMessage() {
		return errorMessage;
	}
}
