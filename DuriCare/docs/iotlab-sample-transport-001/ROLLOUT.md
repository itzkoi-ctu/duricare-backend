# Review and operator rollout

Keep manual sample and HTTPopt-inOFF through source review/merge/deploy. No Compose, workflow or VPS file change included. After human deployment, verify exact new image and isolatedpool/sourceproof/privatecatalog, sole-writer inventory and target versions. Check both configured URIs before computing exact pairpin; never print credentials or render resolvedCompose secrets. No automaticprovidercheck during startup.

A separately reviewed temporary operator record must disclose unencrypted IoTLabcredentials/data, exactproviderpairpin, currentFarm/Zone/Sensor/mapping/assignment, <=24h eligiblewindow, newUUID and4HTTP/10rows/90s limits. Purepolicy failure now occurs before admission; existingterminalreceipts stay readable and immutable. Do not infer success from201 or processfailureCode:null.

Human alone invokes live recreate/restore. No autonomouspolling, indefiniteenablement, automaticUUIDreplacement or hiddenhistorybackfill. Turn manualsample/HTTPopt-inOFF after window and independently read retainedreceipt/readings plus unchangedmetadata. OFFdoes not rollback committed data. Preserve any partial/unknownhistory; no cleanup/drop/rolechanges. HTTPS failures never fall back toHTTP. A tunnel/localTLSwrapper does not encrypt a later remoteHTTPsegment.

This release has no migration, so same-image configuration rollback only disables the manualpath and closes ownedresources. Fullimage rollback/crash proof remains separate. Do not use the old abortedS3UUID to retry. Allolder-than30days data remains ineligible without separate reviewed contract/migration.
