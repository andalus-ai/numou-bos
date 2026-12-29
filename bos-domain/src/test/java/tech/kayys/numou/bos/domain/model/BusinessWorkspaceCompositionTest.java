package tech.kayys.numou.bos.domain.model;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.foundation.domain.tenant.TenantId;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class BusinessWorkspaceCompositionTest {
    private static final TenantId TENANT = TenantId.of(UUID.fromString("a0b1c2d3-e4f5-4678-9012-3456789abcde"));

    @Test void sortsNavigationDeterministicallyWithoutOwningHostContext() {
        var composition = new BusinessWorkspaceComposition(UUID.randomUUID(), TENANT, "host-ws-1", null,
                List.of(new WorkspaceContextReference(WorkspaceContextReference.Kind.ORGANIZATION, "org-1")),
                List.of(
                        new WorkspaceApplicationEntry("finance", "core-2", "nav.finance", "finance.home", "operations", 20, "finance.read"),
                        new WorkspaceApplicationEntry("commerce", "core-1", "nav.commerce", "commerce.home", "operations", 10, null)),
                1);
        assertEquals(List.of("commerce", "finance"),
                composition.applications().stream().map(WorkspaceApplicationEntry::applicationId).toList());
        assertNull(composition.suiteInstanceReference());
    }

    @Test void supportsFocusedApplicationCompositionWithoutSuite() {
        var composition = new BusinessWorkspaceComposition(UUID.randomUUID(), TENANT, "host-ws-1", null,
                List.of(), List.of(new WorkspaceApplicationEntry(
                        "accounting", "core-accounting-1", "nav.accounting", "accounting.home", "main", 0, null)), 1);
        assertEquals(1, composition.applications().size());
    }

    @Test void rejectsDuplicateRoutesAndInvalidRevision() {
        var first = new WorkspaceApplicationEntry("finance", "core-1", "nav.finance", "home", "main", 0, null);
        var second = new WorkspaceApplicationEntry("commerce", "core-2", "nav.commerce", "home", "main", 1, null);
        assertThrows(IllegalArgumentException.class, () -> new BusinessWorkspaceComposition(
                UUID.randomUUID(), TENANT, "host-ws-1", null, List.of(), List.of(first, second), 1));
        assertThrows(IllegalArgumentException.class, () -> new BusinessWorkspaceComposition(
                UUID.randomUUID(), TENANT, "host-ws-1", null, List.of(), List.of(first), 0));
    }

    @Test void rejectsDuplicateApplicationsAndContextReferences() {
        var app = new WorkspaceApplicationEntry("finance", "core-1", "nav.finance", "finance.home", "main", 0, null);
        assertThrows(IllegalArgumentException.class, () -> new BusinessWorkspaceComposition(
                UUID.randomUUID(), TENANT, "host-ws-1", null, List.of(), List.of(app, app), 1));
        var context = new WorkspaceContextReference(WorkspaceContextReference.Kind.VENTURE, "venture-1");
        assertThrows(IllegalArgumentException.class, () -> new BusinessWorkspaceComposition(
                UUID.randomUUID(), TENANT, "host-ws-1", null, List.of(context, context), List.of(app), 1));
    }
}
