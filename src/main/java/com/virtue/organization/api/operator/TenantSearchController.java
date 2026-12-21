package com.virtue.organization.api.operator;

import com.virtue.organization.api.paging.Page;
import com.virtue.organization.api.paging.PageRequest;
import com.virtue.organization.domain.tenant.TenantDirectory;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Finding a gym and reading it, on the operator port. */
@RestController
@RequestMapping("/operator/v1/tenants")
public class TenantSearchController {

    private final TenantDirectory directory;

    public TenantSearchController(TenantDirectory directory) {
        this.directory = directory;
    }

    /** A POST because the list of gyms does not fit in an address. */
    @PostMapping("/search")
    public Page<TenantSummaryResponse> search(@Valid @RequestBody SearchTenantsRequest request) {
        PageRequest page = PageRequest.of(request.limit(), request.cursor());
        var found = directory.search(request.text(), request.status(), request.tenantIds(),
                page.after().orElse(null), page.limit());
        var items = found.stream().limit(page.limit()).map(TenantSummaryResponse::of).toList();
        return found.size() > page.limit()
                ? Page.of(items, PageRequest.encode(items.getLast().tenantId()))
                : Page.last(items);
    }

    @GetMapping("/{tenantId}")
    public TenantDetailResponse detail(@PathVariable UUID tenantId) {
        return TenantDetailResponse.of(directory.detail(tenantId));
    }
}
