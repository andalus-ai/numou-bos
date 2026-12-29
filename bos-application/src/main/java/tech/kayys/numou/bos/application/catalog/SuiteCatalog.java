package tech.kayys.numou.bos.application.catalog;

import java.util.Optional;
import tech.kayys.numou.bos.domain.identity.SuiteId;
import tech.kayys.numou.bos.domain.identity.PublisherId;
import tech.kayys.numou.bos.domain.model.SuiteDefinition;
import tech.kayys.numou.bos.domain.model.SuiteVersion;

/** Read-only catalog port. Implementations must return immutable, publisher-authorized versions. */
public interface SuiteCatalog {
    Optional<SuiteDefinition> findPublished(SuiteId suiteId, SuiteVersion version);
    Optional<SuiteDefinition> findLatestPublished(SuiteId suiteId);
    // Publisher-scoped listing belongs in a paginated query contract when catalog persistence is introduced.
}
