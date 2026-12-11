package org.openl.rules.model.scaffolding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

import org.openl.rules.model.scaffolding.data.DataModel;

@EqualsAndHashCode
public class ProjectModel {

    @Getter
    @Setter
    private String name;
    @Getter
    private boolean isRuntimeContextProvided;
    @Getter
    private Set<DatatypeModel> datatypeModels = new HashSet<>();
    /** The vocabulary datatypes the OpenAPI enums declare, in the order they were met. */
    @Getter
    @Setter
    private List<VocabularyModel> vocabularyModels = new ArrayList<>();
    private List<SpreadsheetModel> spreadsheetModels;
    @Getter
    private List<DataModel> dataModels = new ArrayList<>();
    @EqualsAndHashCode.Exclude
    private Set<String> includeMethodFilter;
    /*
     * Spreadsheets which will be generate through interface. for case, when isRuntimeContextProvided is true, but these
     * spreadsheets don't have it.
     */
    @Getter
    private List<SpreadsheetModel> notOpenLModels = new ArrayList<>();

    public ProjectModel() {
    }

    public ProjectModel(String name,
                        boolean isRuntimeContextProvided,
                        Set<DatatypeModel> datatypeModels,
                        List<DataModel> dataModels,
                        List<SpreadsheetModel> spreadsheetModels,
                        List<SpreadsheetModel> modelsForInterface) {
        this.name = name;
        this.isRuntimeContextProvided = isRuntimeContextProvided;
        this.datatypeModels = datatypeModels;
        this.dataModels = dataModels;
        this.spreadsheetModels = Optional.ofNullable(spreadsheetModels).orElseGet(Collections::emptyList);
        this.notOpenLModels = modelsForInterface;
    }

    public List<SpreadsheetModel> getSpreadsheetResultModels() {
        return spreadsheetModels;
    }

    public Set<String> getIncludeMethodFilter() {
        if (includeMethodFilter == null) {
            includeMethodFilter = Stream.concat(spreadsheetModels.stream(), dataModels.stream())
                    .filter(MethodModel::isInclude)
                    .map(x -> x.getPathInfo().getFormattedPath())
                    .collect(Collectors.toSet());
        }
        return includeMethodFilter;
    }
}
