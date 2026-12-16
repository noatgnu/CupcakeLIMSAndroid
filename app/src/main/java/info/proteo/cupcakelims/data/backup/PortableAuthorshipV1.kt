package info.proteo.cupcakelims.data.backup

import info.proteo.cupcakelims.data.db.RecordAuthorEntity

internal fun PortableAnnotationRecordV1.withAuthor(author: RecordAuthorEntity?) =
    if (author == null) this else copy(createdByServerId = author.authorServerId?.toString(), createdByUsername = author.authorUsername)

internal fun PortableReagentActionRecordV1.withAuthor(author: RecordAuthorEntity?) =
    if (author == null) this else copy(createdByServerId = author.authorServerId?.toString(), createdByUsername = author.authorUsername)

internal fun PortableTimeKeeperRecordV1.withAuthor(author: RecordAuthorEntity?) =
    if (author == null) this else copy(createdByServerId = author.authorServerId?.toString(), createdByUsername = author.authorUsername)

internal fun PortableSessionRecordV1.withOwner(author: RecordAuthorEntity?) =
    if (author == null) this else copy(
        source = source.copy(
            ownerServerId = source.ownerServerId ?: author.authorServerId?.toString(),
            ownerUsername = author.authorUsername
        )
    )

internal fun PortableProtocolRecordV1.withOwner(author: RecordAuthorEntity?) =
    if (author == null) this else copy(
        source = source.copy(
            ownerServerId = source.ownerServerId ?: author.authorServerId?.toString(),
            ownerUsername = author.authorUsername
        )
    )
