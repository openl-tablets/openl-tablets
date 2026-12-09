package org.openl.studio.settings.rest.controller;

import java.io.IOException;
import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.openl.rules.webstudio.web.admin.RepositoryValidationException;
import org.openl.rules.webstudio.web.admin.SettingsService;
import org.openl.studio.security.AdminPrivilege;
import org.openl.studio.settings.model.repositories.RepositoriesBatchModel;
import org.openl.studio.settings.model.repositories.RepositoriesBatchRequest;
import org.openl.studio.settings.service.repositories.DesignRepositorySettingsService;
import org.openl.studio.settings.service.repositories.ProductionRepositorySettingsService;
import org.openl.studio.settings.service.repositories.RepositorySettingsService;

@RestController
@RequestMapping("/admin/settings/repos")
@RequiredArgsConstructor
@Tag(name = "Settings: Repositories")
@Validated
@AdminPrivilege
public class RepositorySettingsController {

    private final DesignRepositorySettingsService designRepositorySettingsService;
    private final ProductionRepositorySettingsService productionRepositorySettingsService;
    private final SettingsService settingsService;

    @Operation(description = "msg.repository-settings.batch-update.desc", summary = "msg.repository-settings.batch-update.summary")
    @PostMapping(value = "/batch", consumes = MediaType.APPLICATION_JSON_VALUE)
    public void batchUpdate(@RequestBody @Valid RepositoriesBatchRequest request) throws IOException, RepositoryValidationException {
        processBatchRepository(request.getDesign(), designRepositorySettingsService);
        processBatchRepository(request.getProduction(), productionRepositorySettingsService);
        settingsService.commit();
    }

    private void processBatchRepository(RepositoriesBatchModel request, RepositorySettingsService service) throws IOException, RepositoryValidationException {
        if (request == null) {
            return;
        }
        if (request.getDelete() != null) {
            for (String repo : request.getDelete()) {
                if (service.exists(repo)) {
                    service.delete(repo);
                }
            }
        }
        if (request.getCreateOrUpdate() != null) {
            for (var repo : request.getCreateOrUpdate()) {
                var configuration = service.transform(repo);
                service.validate(configuration);
                service.store(configuration);
            }
        }
    }

    @Operation(description = "msg.repository-settings.revert.desc", summary = "msg.repository-settings.revert.summary")
    @DeleteMapping
    public void revertConfiguration() throws IOException {
        designRepositorySettingsService.revert();
        productionRepositorySettingsService.revert();
        settingsService.commit();
    }
}
