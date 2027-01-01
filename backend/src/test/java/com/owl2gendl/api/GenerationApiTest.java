package com.owl2gendl.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.jayway.jsonpath.JsonPath;

/** What a client sees of EL generation and of axioms that could not be generated. */
@SpringBootTest
@AutoConfigureMockMvc
class GenerationApiTest {

	private static final String TWO_PROPERTIES_FIVE_TRANSITIVITY_AXIOMS = """
			{"targetProfile": "EL", "seed": 1,
			 "entityCounts": {"classes": 5, "objectProperties": 2, "dataProperties": 0, "individuals": 0},
			 "constructs": {"TRANSITIVE_PROPERTY": 5}}""";

	@Autowired
	private MockMvc mvc;

	@Test
	void aJobReportsAxiomsThatCouldNotBeGenerated() throws Exception {
		String created = mvc.perform(post("/api/generations").contentType(MediaType.APPLICATION_JSON)
				.content(TWO_PROPERTIES_FIVE_TRANSITIVITY_AXIOMS))
				.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
		String url = "/api/generations/" + JsonPath.read(created, "$.jobId");

		for (int i = 0; i < 300 && !isFinished(url); i++) {
			Thread.sleep(100);
		}
		mvc.perform(get(url))
				.andExpect(jsonPath("$.variants[0].status").value("COMPLETED"))
				.andExpect(jsonPath("$.variants[0].verification.profileGuaranteeSatisfied").value(true))
				.andExpect(jsonPath("$.variants[0].shortfalls.length()").value(1))
				.andExpect(jsonPath("$.variants[0].shortfalls[0].constructId").value("TRANSITIVE_PROPERTY"))
				.andExpect(jsonPath("$.variants[0].shortfalls[0].requested").value(5))
				.andExpect(jsonPath("$.variants[0].shortfalls[0].generated").value(2));
	}

	private boolean isFinished(String url) throws Exception {
		String status = JsonPath.read(mvc.perform(get(url)).andReturn().getResponse().getContentAsString(), "$.status");
		return status.equals("COMPLETED") || status.equals("FAILED");
	}

	@Test
	void theSynchronousEndpointFollowsTheTargetProfile() throws Exception {
		mvc.perform(post("/api/generate?format=FUNCTIONAL").contentType(MediaType.APPLICATION_JSON).content("""
				{"targetProfile": "EL", "seed": 1, "constructs": {"OBJECT_SOME_VALUES_FROM": 200}}"""))
				.andExpect(status().isOk())
				.andExpect(header().string("X-Missing-Axiom-Count", "0"))
				.andExpect(content().string(containsString("ObjectSomeValuesFrom")))
				.andExpect(content().string(not(containsString("ObjectUnionOf"))));
	}
}
