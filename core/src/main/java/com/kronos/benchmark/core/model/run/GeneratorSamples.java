package com.kronos.benchmark.core.model.run;

import java.util.List;

/** The load generator during one execution, one entry per second and one for the rest at the end. In an object, so that the file can grow. */
public record GeneratorSamples(List<GeneratorSample> samples) {

    /** The name of the file in the folder of the execution. */
    public static final String FILE = "generator.json";
}
