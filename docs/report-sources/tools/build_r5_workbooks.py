"""Fill the SEP490 Test Cases and Unit Test workbooks from the real test suites.
Usage: build_r5_workbooks.py guide_dir old_unit_xls be_tests.json e2e_ci.log out_dir"""
import copy, datetime, json, os, re, sys
import openpyxl, xlrd

GUIDE, OLD_UT, BE_JSON, E2E_LOG, OUT = (sys.argv[1:6] if __name__ == '__main__' else os.environ['R5_ARGS'].split('|'))
BE = json.load(open(BE_JSON, encoding='utf-8'))
E2E = []
for line in open(E2E_LOG, encoding='utf-8', errors='ignore'):
    m = re.search(r'\[chromium\] › (e2e/[\w-]+\.spec\.ts):\d+:\d+ › (.+?) \(\d', line)
    if m and (m.group(1), m.group(2)) not in E2E:
        E2E.append((m.group(1), m.group(2)))

RUN = {'BE': ('28/11/2026', 'GitHub Actions CI, STEMotion_BE run 46116448700 (c469204)'),
       'FE': ('28/11/2026', 'GitHub Actions CI, STEMotion_FE run 46118025923 (5d4a2c8)'),
       'E2E': ('28/11/2026', 'GitHub Actions E2E, STEMotion_FE run 46118025922 (5d4a2c8)'),
       'RD': ('12/11/2026', 'GitHub Actions CI, STEMotion_RENDER run 43290974911 (b5c2073)')}


DESC_OVR = {'AT24': 'An Admin without an active Reviewer seat cannot approve a script or a video (D-ADM)',
            'RF11_RUBRIC_SCRIPT': 'Reviewer records the STEM rubric with the script approval', 'RF11_RUBRIC_VIDEO': 'Reviewer records the STEM rubric with the video approval',
            'RF11_FINGERPRINT_RENDER_REVIEW_PUBLISH': 'A changed fingerprint blocks render, video review and publish',
            'RF08_QUOTA_NO_RETRY': 'A YouTube quota error is not retried and is shown as FAILED', 'RF08_PUBLISH_NOT_CONNECTED_409': 'Publishing to YouTube without a connected channel answers 409',
            'RF08_STATUS_NEVER_RETURNS_TOKEN': 'The channel status never returns a token', 'AT16_LOWER_SECONDARY_VALID': 'A valid lower-secondary brief passes the catalogue rules',
            'AT16_PRIMARY_INVALID': 'An invalid primary brief is refused by the catalogue rules'}


def human(m):
    if m in DESC_OVR:
        return DESC_OVR[m]
    if re.match(r'^[A-Z0-9_]+$', m):
        return m.replace('_', ' ')
    s = re.sub(r'([a-z0-9])([A-Z])', r'\1 \2', m).replace('_', ' ')
    return s[0].upper() + s[1:].lower() if s else s


def be(cls, key):
    c = BE[cls]
    for t in c['tests']:
        if t['m'] == key or (t['dn'] and t['dn'].startswith(key)):
            return ('BE', f"{c['path']} :: {t['m']}", t['dn'] or human(t['m']))
    raise KeyError(f'{cls}.{key}')


def e2e(prefix):
    for spec, title in E2E:
        if title.startswith(prefix) or (' › ' in title and title.split(' › ', 1)[1].startswith(prefix)):
            return ('E2E', f'STEMotion_FE/{spec} :: {title}', title.split(' › ')[-1])
    raise KeyError(prefix)


def fe(path, title):
    return ('FE', f'STEMotion_FE/{path} :: {title}', title)


def rd(path, title):
    return ('RD', f'STEMotion_RENDER/{path} :: {title}', title)


MP, ALT, DR, EP = 'Feature: main path', 'Feature: alternative flow', 'Feature: data or rule', 'Feature: exception or permission'
UC, EPT, BV, DT, ST = 'Use case testing', 'Equivalence partitioning', 'Boundary value', 'Decision table', 'State transition'
FEATURES = [
    ('F-01', 'Account provisioning and login', 'WF-01', 'Phan Phước Long Trì', 'FR-01 to FR-05, FR-56 to FR-60', [
        (MP, 'System', UC, e2e('DS-01a: a new member must change')), (ALT, 'System', UC, e2e('Google-only login uses the actual FE callback')),
        (DR, 'Component', EPT, be('UsernameLoginTest', 'usernameIsCanonicalAndEmailIsNotQueried')), (DR, 'Component', BV, be('JwtServiceTest', 'an expired token is rejected')),
        (DR, 'Component', DT, be('GoogleSignInTest', 'tokens for another app')), (EP, 'Integration', EPT, be('AccountProvisioningAccessTest', 'invalidProvisioningRequestIsRejectedBeforePersistence')),
        (EP, 'Integration', EPT, be('AccountProvisioningAccessTest', 'guestCannotProvisionAnAccount'))]),
    ('F-02', 'Workspace and team management', 'WF-01', 'Phan Phước Long Trì', 'FR-06 to FR-10, BR-01 to BR-04', [
        (MP, 'System', UC, e2e('DS-01a: Admin creates a workspace')), (ALT, 'System', UC, e2e('DS-01b: a Leader assigns roles')),
        (DR, 'Component', BV, be('WorkspaceServiceTest', 'createRefusesATeamThatIsNotThreePeopleCoveringEveryRole')), (DR, 'Component', DT, be('WorkspaceServiceTest', 'noChangeMayLeaveACoveredRoleWithoutAnActiveMember')),
        (DR, 'Component', EPT, be('WorkspaceServiceTest', 'aSecondMemberOfARoleCanLeaveAndAnIncompleteLegacyWorkspaceCanStillBeChanged')),
        (EP, 'Integration', EPT, be('ResourceAccessInterceptorTest', 'guardsWorkspaceMemberManagement')), (EP, 'Integration', EPT, be('WorkspaceAccessTest', 'membersCannotReadAnotherWorkspace'))]),
    ('F-03', 'Clip project and scene-by-scene script with version history', 'WF-02', 'Nguyễn Việt Hoàng', 'FR-11 to FR-15, BR-05, BR-06, BR-10', [
        (MP, 'System', UC, e2e('DS-02a: Writer drafts the script')), (ALT, 'System', UC, e2e('DS-02b: a save from a stale tab')),
        (DR, 'Component', ST, be('DraftRevisionTest', 'a save from an older revision is a 409')), (DR, 'Component', EPT, be('DraftRevisionTest', 'requiredRevisionFlagRefusesLegacySaveBeforeMutation')),
        (DR, 'Component', BV, be('DraftRevisionTest', 'a save from the current revision is applied')), (EP, 'Integration', EPT, be('ScriptDraftAccessTest', 'guestCannotSaveDraft')),
        (EP, 'Integration', EPT, be('WorkspaceAccessTest', 'nonWriterCannotEditDraft'))]),
    ('F-04', 'AI script assistance', 'WF-02', 'Nguyễn Việt Hoàng', 'FR-18 to FR-22, BR-12', [
        (MP, 'Integration', UC, be('AiScriptServiceTest', 'preservesArcAndSegmentsInResultAndKeepsArcOptionalInSchema')), (ALT, 'Integration', UC, be('AiScriptServiceTest', 'olderJsonRequestsWithoutBriefRemainCompatible')),
        (DR, 'Component', EPT, be('AiScriptServiceTest', 'invalidTopicStillThrowsBadRequestWithoutArcEvenWhenWriterProvidesBrief')), (DR, 'Component', BV, be('AiScriptServiceTest', 'rejectsOverlongBriefAtHttpValidationBeforeCallingGemini')),
        (DR, 'Component', EPT, be('AiCostCalculatorTest', 'estimatesOnlyKnownActualModelAndCompleteTokenCounts')), (EP, 'Integration', EPT, be('AiGatewayTest', 'remoteErrorsKeepTheirMeaningInsteadOfAllBecomingUnavailable')),
        (EP, 'Integration', EPT, be('AiGatewayTest', 'missingRemoteConfigurationNeverFallsBackToEmbeddedGemini'))]),
    ('F-05', 'Script review and approval', 'WF-02', 'Nguyễn Việt Hoàng', 'FR-23 to FR-25, FR-50, FR-51, BR-07, BR-30', [
        (MP, 'System', UC, e2e('DS-02a: Reviewer approves')), (ALT, 'System', UC, e2e('DS-02b + DS-02a: a change request')),
        (DR, 'Component', BV, be('ReviewReasonTest', 'theReasonIsKeptTrimmed')), (DR, 'Component', ST, be('ClipProjectPipelineStatusTest', 'a returned script goes back to DRAFT')),
        (DR, 'Component', EPT, be('ReviewDecisionEventTest', 'unchangedAggregateStillRecordsArtifactDecision')), (EP, 'Integration', EPT, be('ReviewQueueScopeTest', 'the review queue asks for scripts')),
        (EP, 'Integration', EPT, be('StemPostgresTest', 'wrongActorAndAdminWithoutReviewerCannotAssess'))]),
    ('F-06', 'Composition editing with live preview', 'WF-03', 'Trần Nguyễn Hoàng Lê', 'FR-26 to FR-28, FR-52, BR-10', [
        (MP, 'System', UC, e2e('DS-03a: Producer opens the compos')), (ALT, 'Integration', UC, be('CompositionServiceTest', 'two first saves at once')),
        (DR, 'Component', EPT, be('CompositionServiceTest', 'edits go through the same props validation')), (DR, 'Component', DT, be('CompositionServiceTest', 'scenes, their order and their templates stay')),
        (DR, 'Component', ST, be('CompositionServiceTest', 'a script that is not approved has no production draft')), (EP, 'Integration', EPT, be('CompositionAccessTest', 'writerOfTheWorkspaceCannotEditTheProductionDraft')),
        (EP, 'Integration', EPT, be('CompositionAccessTest', 'aSaveWithoutBaseRevisionIsRejected'))]),
    ('F-07', 'Vietnamese TTS narration and duration sync', 'WF-03', 'Trần Nguyễn Hoàng Lê', 'FR-29, FR-53, BR-11', [
        (MP, 'Integration', UC, be('NarrationToolsServiceTest', 'anApprovedScriptsCompositionGetsANewRevisionWithCaptionWords')), (ALT, 'Integration', UC, be('NarrationToolsServiceTest', 'aDraftHasItsSceneRowsTimedByTheWriter')),
        (DR, 'Component', BV, rd('src/fptNarration.test.ts', 'applyNarrationTiming: 7.123 s of speech at 30 fps gives 232 frames')), (DR, 'Component', ST, be('DraftRevisionTest', 'measured durations change the draft')),
        (DR, 'Component', BV, be('NarrationToolsServiceTest', 'aPreviewReadsTheSceneNarrationAndRefusesLongText')), (EP, 'Integration', EPT, be('NarrationToolsServiceTest', 'aStaleBaseRevisionIsRefusedBeforeAnyTtsIsPaidFor')),
        (EP, 'Integration', EPT, be('WorkspaceAccessTest', 'producersUseAiForNarrationAndCaptionsButReviewersDoNot'))]),
    ('F-08', 'Render job with progress and retry', 'WF-03', 'Trần Nguyễn Hoàng Lê', 'FR-32 to FR-34, FR-54, BR-09', [
        (MP, 'System', UC, e2e('DS-03a: Producer renders the MP4')), (ALT, 'System', UC, e2e('DS-03b: a failed render')),
        (DR, 'Component', BV, be('RenderRetryTest', 'the attempt budget is not exceeded')), (DR, 'Component', ST, be('RenderRetryTest', 'after the last attempt the clip falls back')),
        (DR, 'Component', EPT, be('RenderResolutionTest', 'an unknown resolution is rejected')), (EP, 'System', EPT, e2e('DS-03b: a second render while')),
        (EP, 'Integration', EPT, be('RenderServiceClientTest', 'undeployedWorkerReturnsServiceUnavailableWithoutSubmittingAJob'))]),
    ('F-09', 'Clip review with timestamped notes', 'WF-04', 'Phan Thế Trung', 'FR-35 to FR-37, FR-55, BR-07, BR-13', [
        (MP, 'System', UC, e2e('DS-04a: Reviewer pins two')), (ALT, 'System', UC, e2e('DS-04a: Producer sees the r')),
        (DR, 'Component', EPT, be('WebFirstReviewTest', 'a rendered clip of the reviewed revision')), (DR, 'Component', EPT, be('WebFirstReviewTest', 'a clip of an earlier revision')),
        (DR, 'Component', ST, be('WebFirstReviewTest', 'the producer sends the composition for review')), (EP, 'Integration', EPT, be('ProjectAndNoteGuardsTest', 'only the author or an admin deletes a QA note')),
        (EP, 'System', EPT, e2e('DS-04b: a clip with an ope'))]),
    ('F-10', 'Automated pre-publish QA', 'WF-04', 'Phan Thế Trung', 'FR-38, BR-08, BR-12, BR-ST14', [
        (MP, 'Integration', UC, be('ClipQaServiceTest', 'a well-formed clip passes')), (ALT, 'Integration', UC, be('ClipQaServiceTest', 'QA checks the producer')),
        (DR, 'Component', BV, be('ClipQaServiceTest', 'a clip under the minimum length fails')), (DR, 'Component', BV, be('ClipQaServiceTest', 'a scene too short to read fails')),
        (DR, 'Component', EPT, be('ClipQaServiceTest', 'a pale accent colour')), (EP, 'Integration', EPT, be('ClipQaServiceTest', 'narration that cannot be read in time fails')),
        (EP, 'Integration', EPT, be('ClipArtifactServiceTest', 'incompleteAndMissingUrlCannotCreateArtifact'))]),
    ('F-11', 'One-click publishing to YouTube and the internal library with LMS embed', 'WF-04', 'Phan Thế Trung', 'FR-39, FR-40, BR-14', [
        (MP, 'System', UC, e2e('DS-04a: Producer publishes')), (ALT, 'System', UC, e2e('DS-06b: Producer publishes to the library')),
        (DR, 'Component', EPT, be('PublicationFlowTest', 'lmsUsesActualArtifactUrl')), (DR, 'Component', EPT, be('PublicationFlowTest', 'embedRejectsExecutableAndInsecureUrls')),
        (DR, 'Component', DT, be('YoutubePublishAcceptanceTest', 'RF08_QUOTA_NO_RETRY')), (EP, 'Integration', EPT, be('YoutubePublishAcceptanceTest', 'RF08_PUBLISH_NOT_CONNECTED_409')),
        (EP, 'Integration', EPT, be('YoutubePublishAcceptanceTest', 'RF08_STATUS_NEVER_RETURNS_TOKEN'))]),
    ('F-12', 'Media library with filters', 'WF-04', 'Phan Thế Trung', 'FR-41, FR-72', [
        (MP, 'System', UC, fe('src/components/stem (live suite)', 'live P6 library card and combined paging come from frozen BE projection')), (ALT, 'System', UC, fe('src/components/views/MediaLibrary/MediaLibraryView.test.tsx', 'ignores an old subject response and does not refetch unused filter metadata')),
        (DR, 'Component', BV, be('PageParamsTest', BE['PageParamsTest']['tests'][0]['m'])), (DR, 'Component', EPT, fe('src/components/views/MediaLibrary/MediaLibraryView.test.tsx', 'keeps previously loaded clips when a refresh fails')),
        (DR, 'Component', EPT, be('QueryShapeJpaTest', 'project lists: owner name')), (EP, 'Integration', EPT, fe('src/components/views/MediaLibrary/MediaLibraryView.test.tsx', 'shows an error instead of a false empty state and allows retry')),
        (EP, 'Integration', EPT, be('AuthControllerTest', 'a missing principal is rejected as 401'))]),
    ('F-13', 'Admin monitoring and template management', 'WF-03', 'Phan Phước Long Trì', 'FR-42 to FR-44, FR-56', [
        (MP, 'Integration', UC, be('AdminPortalAccessTest', 'adminCanReadAllOverviewEndpoints')), (ALT, 'System', UC, e2e('admin opens the default whitelist')),
        (DR, 'Component', EPT, be('AdminMetricsServiceTest', 'contentCountsDoNotInventProviderUsageOrCost')), (DR, 'Component', BV, be('AdminMetricsServiceTest', 'historicalJobsDoNotBecomeTodaysCompletions')),
        (DR, 'Component', EPT, be('TemplateMetadataTest', 'invalidMetadataFailsBeforePersistence')), (EP, 'Integration', EPT, be('AiUsageAccessTest', 'onlyAdminReadsAiUsage')),
        (EP, 'Integration', EPT, be('AiCostCalculatorTest', 'invalidPricesFailConfigurationInsteadOfGuessing'))]),
    ('F-14', 'STEM catalogue and workspace STEM settings', 'WF-02', 'Trần Nguyễn Hoàng Lê', 'FR-62, BR-ST01 to BR-ST03', [
        (MP, 'Integration', UC, be('StemDemoCatalogAcceptanceTest', 'testImportFirstTimeCreatesAllAndSecondTimeSkipsAll')), (ALT, 'System', UC, e2e('WF-05 STEM strict governance')),
        (DR, 'Component', EPT, be('StemDemoCatalogAcceptanceTest', 'AT16_LOWER_SECONDARY_VALID')), (DR, 'Component', EPT, be('StemDemoCatalogAcceptanceTest', 'AT16_PRIMARY_INVALID')),
        (DR, 'Component', DT, be('StemPostgresTest', 'settingsPinNoBackfillAndInvalidModeRefused')), (EP, 'Integration', EPT, be('StemDemoCatalogAcceptanceTest', 'testImportNonAdminThrows403')),
        (EP, 'Integration', EPT, be('StemDemoCatalogAcceptanceTest', 'testImportConflictThrows409AndKeepsDbUnchanged'))]),
]
FEATURES += [
    ('F-15', 'STEM brief, usage context and S-T-E-M evidence', 'WF-02', 'Trần Nguyễn Hoàng Lê', 'FR-63 to FR-65, BR-ST04 to BR-ST07', [
        (MP, 'Integration', UC, be('StemPostgresTest', 'workflowApproveLinksExactlyOneExistingDecisionAndRetry')), (ALT, 'Integration', UC, be('StemPostgresTest', 'copyMapWrongRollsBackNewVersion')),
        (DR, 'Component', DT, be('StemValidatorTest', 'evidenceNeedsATargetAndMatchingTask')), (DR, 'Component', BV, be('StemValidatorTest', 'limitsAndMissingRevisionHaveFieldErrors')),
        (DR, 'Component', EPT, be('StemValidatorTest', 'unknownClaimsAreRejected')), (EP, 'Integration', EPT, be('StemPostgresTest', 'nullDraftReplayCasAndUnknownFieldApi')),
        (EP, 'Integration', EPT, be('StemPostgresTest', 'freshSchemaAndRlsHaveNoVerifiedOrStrictContent'))]),
    ('F-16', 'STEM validation, rubric review and content fingerprint', 'WF-02', 'Trần Nguyễn Hoàng Lê', 'FR-67 to FR-70, BR-ST08 to BR-ST13', [
        (MP, 'Integration', UC, be('StemRf11AcceptanceTest', 'RF11_RUBRIC_SCRIPT')), (ALT, 'Integration', UC, be('StemRf11AcceptanceTest', 'RF11_RUBRIC_VIDEO')),
        (DR, 'Component', EPT, be('StemFingerprintP5Test', 'sceneReorderAndCueRelationshipChangesAreSemantic')), (DR, 'Component', DT, be('StemValidatorTest', 'strictIsOnlyPureNegativeEvaluator')),
        (DR, 'Component', EPT, be('StemFingerprintP5Test', 'themeChangesContractAndAudioWithoutContentProofIsUnknown')), (EP, 'Integration', EPT, be('StemArtifactP5Test', 'P01ChangedCompositionBlocksPublishEvenExplicitUnverified')),
        (EP, 'Integration', EPT, be('StemRf11AcceptanceTest', 'RF11_FINGERPRINT_RENDER_REVIEW_PUBLISH'))]),
    ('F-17', 'Grounded AI assistance and STEM learning card in the library', 'WF-04', 'Trần Nguyễn Hoàng Lê', 'FR-66, FR-71, BR-ST11, BR-ST12', [
        (MP, 'Integration', UC, be('StemP6HttpTest', 'AI01RealJavaPythonGroundingIsUnverifiedAndDoesNotWriteDraft')), (ALT, 'Integration', UC, be('StemP6HttpTest', 'AI02AcceptOnlyLogsAndStaleAcceptIsRejected')),
        (DR, 'Component', EPT, be('StemGroundedOutputP6Test', 'anAnalysisScoreDoesNotBypassItsSchema')), (DR, 'Component', BV, be('StemGroundedOutputP6Test', 'oversizedModelOutputIsProviderErrorNotUserValidationError')),
        (DR, 'Component', EPT, be('StemGroundedOutputP6Test', 'emptyTerminologyFindingsRemainAdviceOnly')), (EP, 'Integration', EPT, be('StemP6HttpTest', 'AI01ForeignActorAndStaleRevisionRejectedBeforeProvider')),
        (EP, 'Integration', EPT, be('StemP6HttpTest', 'AI01MalformedBoundedRequestsCannotReachProvider'))]),
]
WFS = [
    ('WF-01', 'Set up a workspace team', 'Phan Phước Long Trì', ('E2E', 'STEMotion_FE/e2e/wf01-team-setup.spec.ts (4 steps in sequence)', 'Admin creates the team, a member changes the temporary password, the Leader assigns roles'), 'Auto', 'E2E'),
    ('WF-02', 'Write and approve a STEM script', 'Nguyễn Việt Hoàng', ('MAN', 'Hosted system, project 3be1421f (Test1)', 'Writer creates and submits the script; Reviewer approves it on the hosted system'), 'Manual', 'HOST'),
    ('WF-03', 'Produce and render a clip', 'Trần Nguyễn Hoàng Lê', ('MAN', 'Hosted system, render job 66b0bfa3', 'Producer starts the render; the worker returns a 1080p MP4 and the video moves to IN_QA'), 'Manual', 'HOST'),
    ('WF-04', 'Review and publish a clip', 'Phan Thế Trung', ('MAN', 'Hosted system, publication 0d70dcff', 'Reviewer approves the video; Producer publishes; the clip is uploaded to YouTube as private video hoxd5S1phco'), 'Manual', 'HOST'),
]
TRS = [
    ('TR-01', '(new) → script DRAFT: Writer creates the project', 'Nguyễn Việt Hoàng', be('ClipProjectPipelineStatusTest', 'a fresh draft reads as DRAFT')),
    ('TR-02', 'DRAFT → IN_REVIEW: Writer submits', 'Nguyễn Việt Hoàng', be('ClipProjectPipelineStatusTest', 'a submitted script reads as SCRIPT_REVIEW')),
    ('TR-03', 'IN_REVIEW → APPROVED: Reviewer approves', 'Nguyễn Việt Hoàng', be('ClipProjectPipelineStatusTest', 'an approved script with no clip yet')),
    ('TR-04', 'IN_REVIEW → CHANGE_REQUESTED: Reviewer requests changes', 'Nguyễn Việt Hoàng', be('ReviewHistoryServiceTest', 'decisionsOnScriptsClipsAndCompositionsReadBackWithReasonAndVersion')),
    ('TR-05', 'CHANGE_REQUESTED → IN_REVIEW: Writer resubmits', 'Nguyễn Việt Hoàng', e2e('DS-02a: Writer sees the reason')),
    ('TR-06', 'Video NOT_RENDERED → RENDERING: Producer starts a render', 'Trần Nguyễn Hoàng Lê', be('ClipProjectPipelineStatusTest', 'a running render reads as IN_PRODUCTION')),
    ('TR-07', 'RENDERING → IN_QA: render completed', 'Trần Nguyễn Hoàng Lê', be('ClipArtifactServiceTest', 'createsArtifactWithoutInventingQaOrDuration')),
    ('TR-08', 'RENDERING → NOT_RENDERED: render failed after retries', 'Trần Nguyễn Hoàng Lê', be('RenderRetryTest', 'an unreachable render service does not spin')),
    ('TR-09', 'IN_QA → APPROVED: Reviewer approves the video', 'Phan Thế Trung', be('WebFirstReviewTest', 'approving in the web player')),
    ('TR-10', 'IN_QA → NOT_RENDERED: Reviewer sends the video back', 'Phan Thế Trung', be('WebFirstReviewTest', BE['WebFirstReviewTest']['tests'][5]['dn'][:20])),
    ('TR-11', 'APPROVED → PUBLISHED: Producer publishes', 'Phan Thế Trung', be('PublicationFlowTest', 'internalLibraryCreatesCanonicalAndLegacyRecords')),
    ('TR-12', 'Forbidden: edit a submitted script version', 'Nguyễn Việt Hoàng', be('DraftRevisionTest', 'submittedVersionCannotBeTimedEvenWhenProjectReadWasStillDraft')),
    ('TR-13', 'Forbidden: an Admin without a Reviewer seat approves content', 'Nguyễn Việt Hoàng', be('StemRf11AcceptanceTest', 'AT24')),
    ('TR-14', 'Forbidden: approve a video with an open note', 'Phan Thế Trung', be('WebFirstReviewTest', "only the current clip")),
    ('TR-15', 'Forbidden: start a second render while one runs', 'Trần Nguyễn Hoàng Lê', be('FrozenCompositionRenderTest', 'a render already under way')),
    ('TR-16', 'Forbidden: re-render a published clip', 'Trần Nguyễn Hoàng Lê', be('FrozenCompositionRenderTest', 'a published clip is not rendered again')),
    ('TR-17', 'Forbidden: publish a clip whose QA failed', 'Phan Thế Trung', be('PublicationFlowTest', 'failedQaCannotPublish')),
    ('TR-18', 'Forbidden: publish the same target twice', 'Phan Thế Trung', be('PublicationFlowTest', 'duplicatePlatformCannotProduceAnotherLegacyRecord')),
]
NFRS = [  # id, name, owner, ref text, expected, auto, result, date, tester, note
    ('NFR-01', 'p95 of the AI analysis endpoints ≤ 15 s', 'Trần Nguyễn Hoàng Lê', 'Latency of the real AI analysis calls logged on the hosted system (ai_requests.latency_ms)', 'p95 ≤ 15 s over 20 calls on the hosted system with the real provider', 'Manual', 'Passed', '30/11/2026', 'Nguyễn Việt Hoàng', '31 ANALYSIS calls 17/10 to 14/11/2026: p95 12.15 s, max 14.83 s, none over 15 s (RUN-10). Scene segmentation is outside NFR-01 but slower: p95 21.18 s, 10 of 20 calls over 15 s. Local baseline 13/11/2026 (fake provider): p95 11.91 ms'),
    ('NFR-02', 'Render time of a 60 to 90 s clip at 1080p ≤ 5 min', 'Trần Nguyễn Hoàng Lê', 'Render job timestamps on the hosted render worker (render_jobs, MP4 length by ffprobe)', 'QUEUED to COMPLETED ≤ 300 s for each of 3 renders', 'Manual', 'Failed', '30/11/2026', 'Nguyễn Việt Hoàng', 'Five 1080p renders of 65 to 89 s clips (17/10 to 28/11/2026, RUN-10): 218, 295, 305, 333 and 390 s; 2 of 5 within 300 s. The latest one (28/11, 65 s clip) took 218 s'),
    ('NFR-03', 'p95 latency of dashboard and list endpoints ≤ 3 s, constant query count', 'Phan Thế Trung', 'k6 nfr03-lists.js (200 VUs, 5 min) and QueryShapeJpaTest in CI', 'p95 < 3,000 ms; query count independent of row count', 'Auto', 'Passed', '13/11/2026', 'Phan Thế Trung', 'p95 19.10 ms locally (commit 464f4ff); QueryShapeJpaTest passes in CI'),
    ('NFR-04', 'No silent overwrite under concurrent edits', 'Nguyễn Việt Hoàng', 'STEMotion_BE PostgresConcurrencyTest (embedded PostgreSQL, CI)', 'Every stale save answers 409; nothing is overwritten', 'Auto', 'Passed', '28/11/2026', 'GitHub Actions CI', 'CI run 46116448700'),
    ('NFR-05', 'Role-protected endpoints reject a wrong role or no token', 'Phan Phước Long Trì', 'Negative authorization tests (WorkspaceAccessTest, ResourceAccessInterceptorTest, *AccessTest) in CI', '100 % answer 401 or 403', 'Auto', 'Passed', '28/11/2026', 'GitHub Actions CI', 'CI run 46116448700'),
    ('NFR-06', 'No plaintext password; tokens older than 24 h rejected', 'Phan Phước Long Trì', 'UserProvisioningTest.storesOnlyPasswordHashAndPreservesExistingUsers, JwtServiceTest in CI', '0 plaintext passwords; expired token rejected', 'Auto', 'Passed', '28/11/2026', 'GitHub Actions CI', 'CI run 46116448700'),
    ('NFR-07', 'Requests from an origin outside the configured web origins are refused', 'Phan Phước Long Trì', 'Cross-origin request against the hosted API (evidence/nfr-20261130/nfr07_cors_hosted.sh)', '0 % accepted', 'Manual', 'Passed', '30/11/2026', 'Nguyễn Việt Hoàng', '4 foreign origins (other domain, look-alike domain, other vercel.app subdomain, null) x 3 preflights and 1 GET: 16 of 16 refused with 403; the configured origin is allowed (RUN-08). The production list also allows http://localhost:5173, which should be removed'),
    ('NFR-08', 'WF-01 to WF-04 pass on the supported browsers; MP4 H.264 30 fps output', 'Phan Thế Trung', 'Playwright on Chromium in CI and on Microsoft Edge 158 (RUN-09); WF-01 to WF-04 by hand on Firefox and Safari (RUN-11); ffprobe on the rendered MP4 files', 'All four workflows pass on each browser', 'Auto', 'Passed', '30/11/2026', 'Phan Thế Trung', 'Chromium passes in CI (run 46118025922); Edge passes 23 of 23 WF-01 to WF-04 tests (RUN-09); Firefox and Safari pass WF-01 to WF-04 by hand (RUN-11, browser versions not recorded); every render since 17/10/2026 is MP4 H.264 High 1080p 30 fps with AAC audio. The web build targets Firefox 114+ and Safari 16.4+ (Vite default), so the Firefox 100+ and Safari 15+ floor of Report 3 is not proven'),
]


def fill_test_cases(path_in, path_out):
    wb = openpyxl.load_workbook(path_in)
    cv = wb['Cover']
    cv['B4'] = 'STEMotion - AI-Assisted STEM Video Production Platform Using Remotion'; cv['F4'] = 'Phan Thế Trung'
    cv['B5'] = 'FA26SE054'; cv['F5'] = '29/11/2026'; cv['F6'] = '1.1'; cv['B7'] = 'BE c469204, FE 5d4a2c8, RENDER b5c2073 (main, 28/11/2026)'
    for r in range(1, cv.max_row + 1):
        if cv.cell(r, 1).value == 'Effective Date':
            vals = ['29/11/2026', '1.0', 'All sheets', 'A', 'Test cases rebuilt on the SEP490 workbook v2 from the automated suites and the hosted run of 28/11/2026', 'Report 5; Review 2 Commitment']
            for i, v in enumerate(vals):
                cv.cell(r + 1, 1 + i).value = v
            vals = ['30/11/2026', '1.1', 'Test Cases, Test Runs', 'M', 'NFR-01, NFR-02, NFR-07 and NFR-08 measured (RUN-08 to RUN-11)', 'Report 5 section 5']
            for i, v in enumerate(vals):
                cv.cell(r + 2, 1 + i).value = v
            break
    # Commitment
    cm = wb['Commitment']
    for r in range(1, 11):
        if cm.cell(r, 1).value and 'Committed number' in str(cm.cell(r, 1).value):
            cm.cell(r, 4).value = 82
    items = [(f[0], 'Feature', f[1], f[2], f[3]) for f in FEATURES] + [(w[0], 'Workflow', w[1], w[0], w[2]) for w in WFS] + \
            [(t[0], 'Transition', t[1], '', t[2]) for t in TRS] + [(n[0], 'NFR', n[1], '', n[2]) for n in NFRS]
    for i, (iid, kind, name, wf, owner) in enumerate(items):
        r = 12 + i
        cm.cell(r, 1).value, cm.cell(r, 2).value, cm.cell(r, 3).value, cm.cell(r, 4).value, cm.cell(r, 5).value = iid, kind, name, wf, owner
        for c in range(6, 15):  # keep template formulas; copy the row-12 formula only where a row has none
            if cm.cell(r, c).value in (None, ''):
                src = cm.cell(12, c).value
                if isinstance(src, str) and src.startswith('='):
                    cm.cell(r, c).value = re.sub(r'(?<![A-Z$])([A-N]|\$[A-N])12', lambda m: m.group(1) + str(r), src)
    for r in range(12 + len(items), 112):
        for c in range(1, 6):
            cm.cell(r, c).value = None
    # Test cases
    ws = wb['Test Cases']
    xform = ws.cell(6, 24).value
    for r in range(6, 306):
        for c in list(range(1, 24)) + [25, 26]:
            ws.cell(r, c).value = None
        if ws.cell(r, 24).value in (None, '') and xform:
            ws.cell(r, 24).value = re.sub(r'([A-Z])6', lambda m: m.group(1) + str(r), xform)
    r = 6
    n = 0

    def put(covers, typ, wf, level, tech, related, ref, expected, auto, owner, result='Passed', date=None, tester=None, note=''):
        nonlocal r, n
        n += 1
        src, where, desc = ref
        d, t = (RUN[src] if src in RUN else (date, tester))
        vals = [f'TC-{n:03d}', desc, covers, typ, wf, level, tech, related, '', f'Run {where}', '', expected, auto, owner, result, d if result != 'Pending' else '', t if result != 'Pending' else '']
        for c, v in enumerate(vals, 1):
            ws.cell(r, c).value = v
        ws.cell(r, 26).value = note
        r += 1

    def header(text):
        nonlocal r
        ws.cell(r, 1).value = text
        r += 1

    for fid, name, wf, owner, related, rows in FEATURES:
        header(f'{fid} {name}')
        for typ, level, tech, ref in rows:
            expected = {MP: 'The main path of the use case completes with the expected state and data', ALT: 'The alternative flow ends in the expected state',
                        DR: 'The rule holds: valid input accepted, invalid or out-of-range input refused with the documented code', EP: 'The request is refused (4xx) and nothing is written'}[typ]
            put(fid, typ, wf, level, tech, related, ref, expected, 'Auto', owner)
    header('Main workflows')
    for wid, name, owner, ref, auto, src in WFS:
        if src == 'HOST':
            put(wid, 'E2E workflow', wid, 'System', UC, '', ref, 'The workflow ends in the business outcome of the Review 2 Commitment', 'Manual', owner, 'Passed', '28/11/2026', 'Nguyễn Việt Hoàng', 'Hosted system run; evidence in Report 5 section 6')
        else:
            put(wid, 'E2E workflow', wid, 'System', UC, '', ref, 'The workflow ends in the business outcome of the Review 2 Commitment', 'Auto', owner)
    header('State transitions (Report 3 section 4.4)')
    for tid, name, owner, ref in TRS:
        put(tid, 'State transition', '', 'Integration' if ref[0] == 'BE' else 'System', ST, name, ref, 'Valid transition reaches the new state; forbidden transition is refused and changes nothing', 'Auto', owner)
    header('Non-functional requirements (Report 3 section 7)')
    for nid, name, owner, refx, exp, auto, res, d, t, note in NFRS:
        put(nid, 'NFR', '', 'System', 'Other', name, ('NFR', refx, name), exp, auto, owner, res, d, t, note)
    # Demo scenarios
    ds = wb['Demo Scenarios']
    demo = [
        ('DS-01a', 'WF-01', 'Main', 'Admin account; 3 active users', 'Admin creates a workspace with the 3 users; a member changes the temporary password; the Leader changes a role', 'Workspace with 3 ACTIVE members; role changed', 'Phan Phước Long Trì', 'Pending', '', 'Covered in CI by wf01-team-setup.spec.ts; hosted rehearsal planned before 06/12/2026'),
        ('DS-01b', 'WF-01', 'Exception', 'Same seed; only writer and reviewer selected', 'Admin creates a workspace without a PRODUCER; the Leader tries to remove a member', '400 missing [PRODUCER], nothing created; 403 for the Leader', 'Phan Phước Long Trì', 'Pending', '', 'Covered in CI (DS-01b tests)'),
        ('DS-02a', 'WF-02', 'Main', 'Test1 workspace; KHTN 8 topic', 'Writer creates the project and submits the script; Reviewer approves', 'Script APPROVED', 'Nguyễn Việt Hoàng', 'Passed', '28/11/2026', 'Hosted system, project 3be1421f-e11c-4840-a05d-f4ac60e308f0'),
        ('DS-02b', 'WF-02', 'Exception', 'Same project open in two tabs', 'Both tabs save from the same revision; Reviewer requests changes without a reason', '409 STALE_REVISION; 400 for the missing reason', 'Nguyễn Việt Hoàng', 'Pending', '', 'Covered in CI by wf02-script.spec.ts (DS-02b)'),
        ('DS-03a', 'WF-03', 'Main', 'Approved project; worker and TTS available', 'Producer starts a 1080p render', 'Job COMPLETED, video IN_QA, MP4 plays', 'Trần Nguyễn Hoàng Lê', 'Passed', '28/11/2026', 'Hosted system, render job 66b0bfa3-c89a-448b-b8ea-dd48b0db175f'),
        ('DS-03b', 'WF-03', 'Exception', 'Render worker stopped', 'Producer starts a render, then a second one', 'FAILED after retries, NOT_RENDERED; 409 for the second start', 'Trần Nguyễn Hoàng Lê', 'Pending', '', 'Covered in CI by wf03-production.spec.ts (DS-03b)'),
        ('DS-04a', 'WF-04', 'Main', 'Clip IN_QA with an MP4', 'Reviewer approves the video; Producer publishes to library and YouTube', 'Video PUBLISHED; YouTube upload UPLOADED (private)', 'Phan Thế Trung', 'Passed', '28/11/2026', 'Hosted system, publication 0d70dcff; YouTube video hoxd5S1phco'),
        ('DS-04b', 'WF-04', 'Exception', 'Clip IN_QA with one open note', 'Reviewer approves with the note open; Producer publishes to YouTube with the channel disconnected', '400 resolve the open note; YouTube refused with a reconnect message', 'Phan Thế Trung', 'Pending', '', 'Covered in CI by wf04-review-publish.spec.ts (DS-04b)'),
    ]
    for i, row in enumerate(demo):
        for c, v in enumerate(row, 1):
            ds.cell(6 + i, c).value = v
    # Test runs
    tr = wb['Test Runs']
    tr['D4'] = 'STEMotion_BE: mvn -B verify; STEMotion_FE: npm test and npx playwright test; STEMotion_RENDER: npm test (each run by GitHub Actions on push to main)'
    runs = [
        ('RUN-01', '12/11/2026', 'STEMotion_RENDER b5c2073', 'GitHub Actions, Node 20', 'Render worker unit tests', 36, 36, 0, 0, 'https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_RENDER/actions/runs/43290974911', 'GitHub Actions'),
        ('RUN-02', '13/11/2026', 'STEMotion_BE 464f4ff', 'Local, k6 0.49 in Docker, embedded PostgreSQL', 'Load tests NFR-01, NFR-03 (local baseline)', 2, 2, 0, 0, 'STEMotion_BE/docs/rf-02/RF02_LOADTEST_BASELINE.md', 'Phan Thế Trung'),
        ('RUN-03', '28/11/2026', 'STEMotion_BE c469204', 'GitHub Actions, Java 17, embedded PostgreSQL', 'Back-end unit and integration tests', 658, 641, 0, 17, 'https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_BE/actions/runs/46116448700', 'GitHub Actions'),
        ('RUN-04', '28/11/2026', 'STEMotion_BE c469204', 'GitHub Actions, Python', 'AI service contract tests', 92, 92, 0, 0, 'https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_BE/actions/runs/46116448700', 'GitHub Actions'),
        ('RUN-05', '28/11/2026', 'STEMotion_FE 5d4a2c8', 'GitHub Actions, Node 24', 'Front-end Vitest tests', 300, 300, 0, 0, 'https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_FE/actions/runs/46118025923', 'GitHub Actions'),
        ('RUN-06', '28/11/2026', 'STEMotion_FE 5d4a2c8 with BE E2E server', 'GitHub Actions, Playwright Chromium', 'E2E workflows WF-01 to WF-04, STEM, roles (34); YouTube tests in a second job (3)', 37, 37, 0, 0, 'https://github.com/STEMotion-Capstone-FALL-2026/STEMotion_FE/actions/runs/46118025922', 'GitHub Actions'),
        ('RUN-07', '28/11/2026', 'Hosted release (BE c469204, FE 5d4a2c8)', 'https://stemotion.vercel.app with the hosted API', 'Hosted smoke: STEM 15/15 and collaboration 43/43; manual WF-02 to WF-04 run with project 3be1421f (3)', 61, 61, 0, 0, 'Smoke logs and YouTube video hoxd5S1phco', 'Nguyễn Việt Hoàng'),
        ('RUN-08', '30/11/2026', 'Hosted API (BE c469204)', 'https://stemotion-be.onrender.com, curl', 'NFR-07 cross-origin requests: 4 foreign origins x 4 requests', 16, 16, 0, 0, '1_SEP490/evidence/nfr-20261130/nfr07_cors_hosted.txt', 'Nguyễn Việt Hoàng'),
        ('RUN-09', '30/11/2026', 'STEMotion_FE 5d4a2c8 with BE E2E server (c469204)', 'Team laptop, Playwright with Microsoft Edge 158', 'NFR-08: E2E workflows WF-01 to WF-04 on Edge', 23, 23, 0, 0, '1_SEP490/evidence/nfr-20261130/nfr08_edge_wf01-04.txt', 'Nguyễn Việt Hoàng'),
        ('RUN-10', '30/11/2026', 'Hosted release, records of 17/10 to 28/11/2026', 'Supabase SQL editor, read-only query; ffprobe', 'NFR-01 AI analysis latency (31 calls) and NFR-02 render time (5 renders of 60 to 90 s clips)', 2, 1, 1, 0, '1_SEP490/evidence/nfr-20261130/nfr01_02_result.json', 'Nguyễn Việt Hoàng'),
        ('RUN-11', '30/11/2026', 'Hosted release (FE on stemotion.vercel.app)', 'Firefox and Safari, by hand (versions not recorded)', 'NFR-08: WF-01 to WF-04 on Firefox and Safari (4 workflows x 2 browsers)', 8, 8, 0, 0, 'Reported by Phan Thế Trung to the team on 30/11/2026', 'Phan Thế Trung'),
    ]
    for i, row in enumerate(runs):
        for c, v in enumerate(row, 1):
            tr.cell(6 + i, c).value = v
    # statistics: use cases completed (syllabus) - 67 use cases in Report 3, all built
    st = wb['Test Statistics']
    st['D7'] = 1.0
    st['D8'] = 67
    st['D9'] = 0
    st['D10'] = 0
    wb.save(path_out)
    return n


def build_unit(path_in, old_xls, path_out):
    wb = openpyxl.load_workbook(path_in)
    book = xlrd.open_workbook(old_xls)
    tpl = wb['Function1']
    names = [s for s in book.sheet_names() if re.match(r'UT\d+', s)]
    flist = book.sheet_by_name('Functions')
    meta = {}
    for r in range(flist.nrows):
        code = str(flist.cell_value(r, 4)).strip()
        if re.match(r'UT\d+$', code):
            meta[code] = [str(flist.cell_value(r, c)).strip() for c in range(flist.ncols)]
    COVERS = {'UT01': 'F-01; NFR-06', 'UT02': 'F-01; C-03', 'UT03': 'F-02; BR-01 to BR-04', 'UT04': 'F-02; BR-20', 'UT05': 'F-03; BR-10', 'UT06': 'F-04; BR-12', 'UT07': 'F-09; BR-13',
              'UT08': 'F-06, F-07; BR-10, BR-11', 'UT09': 'F-08; BR-09', 'UT10': 'F-10; BR-08', 'UT11': 'F-11; BR-14', 'UT12': 'F-15; BR-ST04 to BR-ST07', 'UT13': 'F-16; BR-ST01 to BR-ST09',
              'UT14': 'F-11; BR-14', 'UT15': 'F-06; BR-10', 'UT16': 'UC-29 to UC-34; BR-30 to BR-32', 'UT17': 'F-11 (web)', 'UT18': 'UC-29 to UC-34 (web)'}
    created = []
    for nm in names:
        sh = book.sheet_by_name(nm)
        code = str(sh.cell_value(1, 2)).strip()
        ws = wb.copy_worksheet(tpl)
        ws.title = nm[:31]
        created.append((code, ws.title))
        ws['C2'] = code
        ws['K2'] = str(sh.cell_value(1, 11)).strip()
        ws['C3'] = str(sh.cell_value(2, 2)).strip()
        ws['K3'] = str(sh.cell_value(2, 11)).strip()
        m = meta.get(code, [])
        ws['C4'] = COVERS.get(code, (m[1] if m else ''))
        ws['C5'] = (m[2] if m else '') + ' (tests in the repository named in the scenarios)'
        req = ''
        for r in range(sh.nrows):
            if str(sh.cell_value(r, 0)).strip() == 'Test requirement':
                req = str(sh.cell_value(r, 2)).strip()
        ws['C6'] = req
        # locate blocks in the old sheet
        cols = [c for c in range(sh.ncols) if re.match(r'UTCID\d+', str(sh.cell_value(8, c)) if sh.nrows > 8 else '')]
        hdr_row = next((r for r in range(sh.nrows) if any(re.match(r'UTCID\d+', str(sh.cell_value(r, c))) for c in range(sh.ncols))), 8)
        cols = [c for c in range(sh.ncols) if re.match(r'UTCID\d+', str(sh.cell_value(hdr_row, c)))][:15]
        sections, cur = {'pre': [], 'inp': [], 'ret': [], 'exc': [], 'log': []}, None
        res = {}
        for r in range(hdr_row + 1, sh.nrows):
            a, b, d = (str(sh.cell_value(r, c)).strip() for c in (0, 1, 3))
            if b.startswith('Precondition'):
                cur = 'pre'; continue
            if b.startswith('Input'):
                cur = 'inp'; continue
            if b.startswith('Return'):
                cur = 'ret'
            if b.startswith('Exception'):
                cur = 'exc'
            if b.startswith('Log'):
                cur = 'log'
            if b.startswith('Type'):
                res['type'] = r; cur = None
            if b.startswith('Passed'):
                res['pf'] = r
            if b.startswith('Executed'):
                res['date'] = r
            if b.startswith('Defect'):
                res['def'] = r
            if cur and d:
                marks = ['O' if str(sh.cell_value(r, c)).strip() == 'O' else None for c in cols]
                sections[cur].append((d, marks))
        slots = {'pre': list(range(12, 15)), 'inp': list(range(16, 27)), 'ret': list(range(29, 33)), 'exc': list(range(34, 37)), 'log': list(range(38, 41))}
        for key, rows_ in slots.items():
            items = sections[key]
            if len(items) > len(rows_):
                head, tail = items[:len(rows_) - 1], items[len(rows_) - 1:]
                merged = ('; '.join(t[0] for t in tail), [('O' if any(t[1][i] for t in tail) else None) for i in range(len(cols))])
                items = head + [merged]
            for rr in rows_:
                ws.cell(rr, 4).value = None
                for i in range(15):
                    ws.cell(rr, 6 + i).value = None
            for rr, (text, marks) in zip(rows_, items):
                ws.cell(rr, 4).value = text
                for i, mk in enumerate(marks):
                    ws.cell(rr, 6 + i).value = mk
        ws['B16'] = 'Input / scenario'
        ws['B22'] = None
        ws['D42'] = 'As stated in the return of each case'
        for i, c in enumerate(cols):
            if 'type' in res:
                ws.cell(45, 6 + i).value = str(sh.cell_value(res['type'], c)).strip() or None
            if 'pf' in res:
                ws.cell(46, 6 + i).value = str(sh.cell_value(res['pf'], c)).strip() or None
            if 'date' in res:
                v = sh.cell_value(res['date'], c)
                if isinstance(v, float) and v > 0:
                    v = xlrd.xldate_as_datetime(v, book.datemode).strftime('%d/%m/%Y')
                ws.cell(47, 6 + i).value = v or None
        for i in range(len(cols), 15):
            for rr in (45, 46, 47):
                ws.cell(rr, 6 + i).value = None
    # functions and statistics sheets
    fl, stt = wb['Functions'], wb['Statistics']
    start_f = next(r for r in range(1, 20) if fl.cell(r, 1).value == 'No') + 1
    start_s = next(r for r in range(1, 20) if stt.cell(r, 1).value == 'No') + 1
    fl['D4'] = 'JDK 17 and Maven with embedded PostgreSQL (STEMotion_BE); Node.js with Vitest (STEMotion_FE); all run by GitHub Actions on push to main.'
    for i, (code, title) in enumerate(created):
        r = start_f + i
        q = f"'{title}'"
        m = meta.get(code, [''] * 8)
        vals = [i + 1, f'={q}!C4', m[2] if len(m) > 2 else '', f'={q}!K2', f'={q}!C2', title, m[6] if len(m) > 6 else '', m[7] if len(m) > 7 else '']
        for c, v in enumerate(vals, 1):
            fl.cell(r, c).value = v
        rs = start_s + i
        sv = [i + 1, f'={q}!C2', f'={q}!A8', f'={q}!C8', f'={q}!F8', f'={q}!K8', f'={q}!L8', f'={q}!M8', f'={q}!N8']
        for c, v in enumerate(sv, 1):
            stt.cell(rs, c).value = v
    end_s = start_s + len(created)
    for r in range(end_s, end_s + 6):
        if stt.cell(r, 1).value and 'Sub total' in str(stt.cell(r, 1).value):
            stt.cell(r, 1).value = None
    stt.cell(end_s, 1).value = 'Sub total'
    for c, col in zip(range(3, 10), 'CDEFGHI'):
        stt.cell(end_s, c).value = f'=SUM({col}{start_s}:{col}{end_s - 1})'
    for nm in ['Function1', 'Function2']:
        del wb[nm]
    for ws in (wb['Cover'],):
        ws['B4'] = 'STEMotion - AI-Assisted STEM Video Production Platform Using Remotion'; ws['F4'] = 'Nguyễn Việt Hoàng'
        ws['B5'] = 'FA26SE054'; ws['F5'] = '29/11/2026'; ws['B7'] = 'BE c469204, FE 5d4a2c8 (main, 28/11/2026)'
    wb.save(path_out)
    return len(created)


if __name__ != '__main__':
    pass
else:
  os.makedirs(OUT, exist_ok=True)
  n = fill_test_cases(os.path.join(GUIDE, 'SEP490_Report5_Test_Cases_v2.xlsx'), os.path.join(OUT, 'Report5_Test Cases.xlsx'))
  u = build_unit(os.path.join(GUIDE, 'SEP490_Report5_Unit_Test_v2.xlsx'), OLD_UT, os.path.join(OUT, 'Report5_Unit Test.xlsx'))
  print('test cases', n, '| unit sheets', u, '| e2e titles', len(E2E))
