package io.github.jgaltidor.wildj.cli;

import java.util.List;

import com.beust.jcommander.converters.IParameterSplitter;

/** Keeps an option's value whole: JCommander splits list values at commas by default. */
public final class NoSplitter implements IParameterSplitter {

    @Override
    public List<String> split(String value) {
        return List.of(value);
    }
}
