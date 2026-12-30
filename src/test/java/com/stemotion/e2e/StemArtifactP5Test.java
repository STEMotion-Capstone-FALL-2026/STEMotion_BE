package com.stemotion.e2e;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.stemotion.StemotionApplication;
import com.stemotion.core.enums.StemEnums.*;
import com.stemotion.domain.auth.entity.*;
import com.stemotion.domain.auth.repository.UserRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.script.entity.*;
import com.stemotion.domain.script.repository.*;
import com.stemotion.domain.workspace.entity.*;
import com.stemotion.domain.workspace.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.net.*;
import java.net.http.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

/** Full Spring/JWT/HTTP/owned PG; only external render/provider integrations are fake. */
class StemArtifactP5Test {
    static final ObjectMapper JSON=new ObjectMapper();static final HttpClient HTTP=HttpClient.newHttpClient();
    static ConfigurableApplicationContext context;static JdbcTemplate db;static String base,writer,reviewer,producer,admin,writerId,reviewerId,producerId;
    String project,version,workspace;
    @BeforeAll static void boot() throws Exception {
        System.setProperty("spring.devtools.restart.enabled","false");
        context=new SpringApplication(StemotionApplication.class,E2eServer.Config.class).run(E2eServer.launchArguments(
            "--server.port=0","--server.address=127.0.0.1","--spring.profiles.active=stem-p5-test","--spring.dotenv.enabled=false",
            "--spring.flyway.locations=classpath:db/migration,classpath:db/auth-v2-e2e,classpath:db/stem-p3,classpath:db/stem-p5",
            "--app.stem.enabled=true","--app.stem.artifact.enabled=true","--app.notification-email.enabled=false",
            // P03 expects YouTube unconfigured; pin it so a developer .env with APP_YOUTUBE_ENABLED=true cannot flip it.
            "--app.youtube.enabled=false",
            "--app.integration.render.max-attempts=3",
            "--app.integration.render.callback-url=http://127.0.0.1:9/unused-p5-test-callback",
            "--logging.level.root=WARN","--logging.level.com.stemotion=WARN","--logging.level.org.hibernate.SQL=WARN",
            "--logging.level.io.zonky.test.db.postgres.embedded.EmbeddedPostgres=INFO"));
        base="http://127.0.0.1:"+((ServletWebServerApplicationContext)context).getWebServer().getPort()+"/api/v1";db=context.getBean(JdbcTemplate.class);
        assertThat(db.queryForObject("select count(*) from flyway_schema_history where success",Integer.class)).isEqualTo(40);
        var tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        List<String> ids=tx.execute(s->{List<String> result=new ArrayList<>();for(String role:List.of("writer","reviewer","producer"))result.add(context.getBean(UserRepository.class).saveAndFlush(User.builder().fullName("TEST_ONLY "+role).username("p5-"+role).passwordHash(context.getBean(PasswordEncoder.class).encode("P5-fixture-only-123")).systemRole(SystemRole.USER).status(User.UserStatus.ACTIVE).mustChangePassword(false).build()).getId());return result;});
        writerId=ids.get(0);reviewerId=ids.get(1);producerId=ids.get(2);
        writer=login("p5-writer","P5-fixture-only-123");reviewer=login("p5-reviewer","P5-fixture-only-123");producer=login("p5-producer","P5-fixture-only-123");admin=login("e2e-admin","E2e-fixture-only-123");
    }
    @AfterAll static void close(){if(context!=null)context.close();}
    @BeforeEach void seed(){
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).execute(s->{
            var users=context.getBean(UserRepository.class);var owner=users.findById(writerId).orElseThrow();
            var ws=context.getBean(WorkspaceRepository.class).saveAndFlush(Workspace.builder().name("TEST_ONLY P5 "+UUID.randomUUID()).createdBy(owner).build());workspace=ws.getId();
            var members=context.getBean(WorkspaceMemberRepository.class);
            for(var pair:List.of(Map.entry(writerId,WorkspaceRole.WRITER),Map.entry(reviewerId,WorkspaceRole.REVIEWER),Map.entry(producerId,WorkspaceRole.PRODUCER)))members.saveAndFlush(WorkspaceMember.builder().workspace(ws).user(users.findById(pair.getKey()).orElseThrow()).role(pair.getValue()).build());
            var p=context.getBean(ClipProjectRepository.class).saveAndFlush(ClipProject.builder().title("TEST_ONLY P5 unverified").subject(StemSubject.Math).gradeLevel("4").fps(30).totalDurationSeconds(20).owner(owner).workspace(ws).scriptStatus(ScriptStatus.APPROVED).videoStatus(VideoStatus.NOT_RENDERED).build());project=p.getId();
            var v=context.getBean(ScriptVersionRepository.class).saveAndFlush(ScriptVersion.builder().project(p).title("TEST_ONLY").versionNo(1).createdBy(owner).status(ScriptStatus.APPROVED).build());version=v.getId();
            var scenes=context.getBean(SceneRepository.class);
            scenes.saveAndFlush(Scene.builder().scriptVersion(v).sceneType(SceneType.TITLE_HERO).title("TEST_ONLY question").narration("TEST_ONLY").durationInFrames(300).props("{\"subtitle\":\"TEST_ONLY\",\"subject\":\"Math\",\"gradeLevel\":\"4\",\"badgeText\":\"TEST_ONLY\"}").orderNo(1).build());
            scenes.saveAndFlush(Scene.builder().scriptVersion(v).sceneType(SceneType.OUTRO).title("TEST_ONLY conclusion").narration("TEST_ONLY").durationInFrames(300).props("{\"summaryPoints\":[\"TEST_ONLY\"],\"nextLessonSuggestion\":\"TEST_ONLY\",\"instructorName\":\"TEST_ONLY\"}").orderNo(2).build());
            return null;
        });
    }
    String path(String action){return "/scripts/"+project+"/"+action;}
    /** The composition carries captions synced from the voice, as submit-video-review requires, then goes to review. */
    HttpResponse<String> submitVideo()throws Exception{com.stemotion.support.NarrationSyncFixture.captionsInPlace(context,project,producerId);return call("POST",path("submit-video-review"),Map.of(),producer);}
    static JsonNode node(HttpResponse<String> r)throws Exception{JsonNode n=JSON.readTree(r.body());return n.has("data")?n.get("data"):n;}
    static String login(String u,String p)throws Exception{var r=call("POST","/auth/login",Map.of("username",u,"password",p),null);assertThat(r.statusCode()).isEqualTo(200);return node(r).path("accessToken").asText();}
    static HttpResponse<String> call(String method,String path,Object body,String token)throws Exception{
        var b=HttpRequest.newBuilder(URI.create(base+path)).header("Content-Type","application/json");if(token!=null)b.header("Authorization","Bearer "+token);
        return HTTP.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
    }
    HttpResponse<String> callback(String job,JsonNode manifest,String url)throws Exception{
        ObjectNode body=JSON.createObjectNode().put("jobId",job).put("status","COMPLETED").put("videoUrl",url);if(manifest!=null)body.set("artifactManifest",manifest);
        var req=HttpRequest.newBuilder(URI.create(base+"/render/callback")).header("Content-Type","application/json").header("X-Render-Api-Key","e2e-worker-key").POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();return HTTP.send(req,HttpResponse.BodyHandlers.ofString());
    }
    JsonNode manifest(String job)throws Exception{
        var row=db.queryForMap("select id,input_hash,payload from stem_p5_snapshots where stage='RENDER_INPUT' and job_id=?",job);JsonNode lineage=JSON.readTree(row.get("payload").toString()).path("lineage");
        return JSON.createObjectNode().put("schemaVersion","stem-render-manifest.v1").put("attemptToken",lineage.path("attemptToken").asText()).put("renderInputHash",row.get("input_hash").toString()).put("snapshotId",row.get("id").toString()).put("rendererVersion",lineage.path("rendererVersion").asText()).put("assurance","BINDING_ONLY");
    }
    String rendered(boolean withManifest)throws Exception{
        var start=call("POST","/render/projects/"+project+"/start",Map.of(),producer);assertThat(start.statusCode()).as(start.body()).isEqualTo(202);String job=node(start).path("jobId").asText();
        var done=callback(job,withManifest?manifest(job):null,"https://example.invalid/"+project+".mp4");assertThat(done.statusCode()).as(done.body()).isEqualTo(200);return job;
    }
    String compositionApproved()throws Exception{
        var submit=submitVideo();assertThat(submit.statusCode()).as(submit.body()).isEqualTo(200);
        var approve=call("POST",path("approve-video"),Map.of("note","TEST_ONLY workflow, not expert approval"),reviewer);assertThat(approve.statusCode()).as(approve.body()).isEqualTo(204);
        return db.queryForObject("select id from render_jobs where project_id=?",String.class,project);
    }
    ObjectNode publishBody(boolean ack){return JSON.createObjectNode().put("title","TEST_ONLY snapshot").put("legacyUnverifiedAcknowledged",ack).put("idempotencyKey","p5-"+UUID.randomUUID()).set("targets",JSON.createArrayNode().add("INTERNAL_LIBRARY"));}
    int count(String stage){return db.queryForObject("select count(*) from stem_p5_snapshots where project_id=? and stage=?",Integer.class,project,stage);}

    @Test void B02CompositionReviewFrozenCallbackPublishAndSnapshotConsumption()throws Exception{
        String job=compositionApproved();assertThat(count("SUBMISSION")).isEqualTo(1);assertThat(count("APPROVAL")).isEqualTo(1);assertThat(count("RENDER_INPUT")).isEqualTo(1);
        var done=callback(job,manifest(job),"https://example.invalid/"+project+".mp4");assertThat(done.statusCode()).as(done.body()).isEqualTo(200);assertThat(count("CLIP")).isEqualTo(1);
        var body=publishBody(false);var pub=call("POST",path("publish"),body,producer);assertThat(pub.statusCode()).as(pub.body()).isEqualTo(201);assertThat(count("PUBLICATION")).isEqualTo(1);
        assertThat(call("POST",path("publish"),body,producer).statusCode()).isEqualTo(201);assertThat(count("PUBLICATION")).isEqualTo(1);
        db.update("update clip_projects set title='TEST_ONLY mutable new title',grade_level='11' where id=?",project);
        var detail=call("GET","/library/clips/"+project,null,writer);assertThat(detail.statusCode()).isEqualTo(200);assertThat(node(detail).path("title").asText()).isEqualTo("TEST_ONLY P5 unverified");assertThat(node(detail).path("gradeLevel").asText()).isEqualTo("4");assertThat(node(detail).path("verificationStatus").asText()).isEqualTo("LEGACY_UNMAPPED");assertThat(node(detail).path("snapshotId").asText()).isNotBlank();
        var filters=call("GET","/library/filters",null,writer);assertThat(node(filters).path("gradeLevels").toString()).contains("4");
    }
    static HttpResponse<byte[]> multipart(String path,String comment,String name,byte[] bytes,String token)throws Exception{
        String line="----stemotion"+UUID.randomUUID();var body=new java.io.ByteArrayOutputStream();var utf8=java.nio.charset.StandardCharsets.UTF_8;
        if(comment!=null)body.write(("--"+line+"\r\nContent-Disposition: form-data; name=\"comment\"\r\nContent-Type: application/json\r\n\r\n"+comment+"\r\n").getBytes(utf8));
        body.write(("--"+line+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+name+"\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(utf8));
        body.write(bytes);body.write(("\r\n--"+line+"--\r\n").getBytes(utf8));
        return HTTP.send(HttpRequest.newBuilder(URI.create(base+path)).header("Content-Type","multipart/form-data; boundary="+line).header("Authorization","Bearer "+token).POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build(),HttpResponse.BodyHandlers.ofByteArray());
    }
    static JsonNode json(HttpResponse<byte[]> r)throws Exception{JsonNode n=JSON.readTree(r.body());return n.has("data")?n.get("data"):n;}
    static HttpResponse<byte[]> download(String comment,String token)throws Exception{
        var b=HttpRequest.newBuilder(URI.create(base+"/qa-comments/"+comment+"/attachment"));if(token!=null)b.header("Authorization","Bearer "+token);return HTTP.send(b.GET().build(),HttpResponse.BodyHandlers.ofByteArray());
    }
    /** Package 4: a note and its reply carry a file; only members of the project can download it. */
    @Test void F01CommentAttachmentIsForProjectMembersOnly()throws Exception{
        var files=((E2eFakes.FakeRenderWorker)context.getBean(com.stemotion.integration.client.RenderServiceClient.class));files.attachments.clear();
        byte[] pdf="%PDF-1.7 nội dung góp ý".getBytes(java.nio.charset.StandardCharsets.UTF_8);String note="{\"content\":\"Xem phiếu góp ý\",\"timestampSec\":3}";
        var sent=multipart(path("qa-comments"),note,"Phiếu góp ý.pdf",pdf,reviewer);assertThat(sent.statusCode()).as(new String(sent.body())).isEqualTo(201);
        var info=json(sent).path("attachment");assertThat(info.path("name").asText()).isEqualTo("Phiếu góp ý.pdf");assertThat(info.path("type").asText()).isEqualTo("application/pdf");assertThat(info.path("size").asLong()).isEqualTo(pdf.length);assertThat(info.has("key")).isFalse();
        String id=json(sent).path("id").asText();
        for(String member:List.of(writer,producer,reviewer)){var got=download(id,member);assertThat(got.statusCode()).isEqualTo(200);assertThat(got.body()).isEqualTo(pdf);assertThat(got.headers().firstValue("Content-Type")).contains("application/pdf");assertThat(got.headers().firstValue("Content-Disposition").orElse("")).startsWith("attachment");assertThat(got.headers().firstValue("X-Content-Type-Options")).contains("nosniff");}
        assertThat(download(id,null).statusCode()).isEqualTo(401);
        String outsider=new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).execute(s->{String name="p5-out-"+UUID.randomUUID().toString().substring(0,8);context.getBean(UserRepository.class).saveAndFlush(User.builder().fullName("TEST_ONLY outsider").username(name).passwordHash(context.getBean(PasswordEncoder.class).encode("P5-fixture-only-123")).systemRole(SystemRole.USER).status(User.UserStatus.ACTIVE).mustChangePassword(false).build());return name;});
        String outside=login(outsider,"P5-fixture-only-123");assertThat(download(id,outside).statusCode()).isEqualTo(403);assertThat(multipart(path("qa-comments"),note,"a.pdf",pdf,outside).statusCode()).isEqualTo(403);
        var reply=multipart("/qa-comments/"+id+"/replies","{\"content\":\"Đã sửa, ảnh kèm theo\"}","sua.png",new byte[]{(byte)0x89,'P','N','G',0x0D,0x0A,0x1A,0x0A,0},writer);assertThat(reply.statusCode()).as(new String(reply.body())).isEqualTo(201);assertThat(files.attachments).hasSize(2);
        var refused=multipart(path("qa-comments"),note,"chay.exe","MZ".getBytes(),reviewer);assertThat(refused.statusCode()).isEqualTo(400);assertThat(new String(refused.body(),java.nio.charset.StandardCharsets.UTF_8)).contains("ATTACHMENT_TYPE").contains("chay.exe");
        byte[] big=Arrays.copyOf(pdf,10*1024*1024+1);assertThat(multipart(path("qa-comments"),note,"lon.pdf",big,reviewer).statusCode()).isEqualTo(413);
        byte[] full=Arrays.copyOf(pdf,10*1024*1024);assertThat(multipart(path("qa-comments"),note,"vua-du.pdf",full,reviewer).statusCode()).isEqualTo(201);
        int before=db.queryForObject("select count(*) from feedback_comments where project_id=?",Integer.class,project);files.off=true;
        try{assertThat(multipart(path("qa-comments"),note,"a.pdf",pdf,reviewer).statusCode()).isEqualTo(503);}finally{files.off=false;}
        assertThat(db.queryForObject("select count(*) from feedback_comments where project_id=?",Integer.class,project)).isEqualTo(before);
        assertThat(call("POST",path("qa-comments"),Map.of("content","Không kèm tệp","timestampSec",1),reviewer).statusCode()).isEqualTo(201);
        // Deleting the note deletes its replies with it, and the files of both.
        assertThat(call("DELETE","/qa-comments/"+id,null,reviewer).statusCode()).isIn(200,204);assertThat(files.attachments).hasSize(1);assertThat(download(id,writer).statusCode()).isEqualTo(404);
    }
    /** Package 4: what the worker read from the MP4 is what every screen shows, also with the worker off. */
    @Test void F02ClipFileDetailsComeFromTheRenderedFile()throws Exception{
        String job=compositionApproved();ObjectNode body=JSON.createObjectNode().put("jobId",job).put("status","COMPLETED").put("videoUrl","https://example.invalid/"+project+".mp4");body.set("artifactManifest",manifest(job));
        body.putObject("file").put("name",job+".mp4").put("sizeBytes",19293798L).put("width",1280).put("height",720).put("fps",29.97).put("durationSec",21.4);
        var req=HttpRequest.newBuilder(URI.create(base+"/render/callback")).header("Content-Type","application/json").header("X-Render-Api-Key","e2e-worker-key").POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();var done=HTTP.send(req,HttpResponse.BodyHandlers.ofString());assertThat(done.statusCode()).as(done.body()).isEqualTo(200);
        var meta=node(call("GET",path("video-metadata"),null,producer));assertThat(meta.path("fileName").asText()).isEqualTo("TEST_ONLY P5 unverified.mp4");assertThat(meta.path("fileSizeBytes").asLong()).isEqualTo(19293798L);assertThat(meta.path("width").asInt()).isEqualTo(1280);assertThat(meta.path("fps").asInt()).isEqualTo(30);assertThat(meta.path("durationSec").asInt()).isEqualTo(21);
        var published=call("POST",path("publish"),publishBody(false),producer);assertThat(published.statusCode()).as(published.body()).isEqualTo(201);
        // The library shows which requirement the clip teaches, with its page, and who approved the video.
        db.update("update clip_projects set curriculum_code='KHTN8.49.8' where id=?",project);var shown=node(call("GET","/library/clips/"+project,null,writer));
        assertThat(shown.path("curriculum").path("page").asInt()).isEqualTo(49);assertThat(shown.path("curriculum").path("text").asText()).isNotBlank();
        assertThat(shown.path("approval").path("reviewerName").asText()).isEqualTo(db.queryForObject("select u.full_name from users u join status_histories h on h.changed_by=u.id where h.project_id=? and h.decision='APPROVED' and h.target_type='COMPOSITION'",String.class,project));
        assertThat(shown.path("approval").path("approvedAt").asText()).isNotBlank();assertThat(shown.path("approval").path("criteria")).isEmpty();
        assertThat(node(call("GET","/library/clips?curriculumCode=KHTN8.49.8",null,writer))).anyMatch(clip->project.equals(clip.path("id").asText()));assertThat(node(call("GET","/library/clips?curriculumCode=KHTN8.49.9",null,writer))).isEmpty();
        var facets=node(call("GET","/library/filters",null,writer));assertThat(facets.path("curriculumCodes").get(0).asText()).isEqualTo("KHTN8.49.8");assertThat(facets.path("curriculumTexts").get(0).asText()).contains(shown.path("curriculum").path("text").asText());
        var file=node(call("GET","/library/clips/"+project,null,writer)).path("file");assertThat(file.path("name").asText()).isEqualTo("TEST_ONLY P5 unverified.mp4");assertThat(file.path("sizeBytes").asLong()).isEqualTo(19293798L);assertThat(file.path("height").asInt()).isEqualTo(720);assertThat(file.path("durationSec").asInt()).isEqualTo(21);
    }
    byte[] workbook()throws Exception{var r=HTTP.send(HttpRequest.newBuilder(URI.create(base+path("workbook"))).header("Authorization","Bearer "+writer).GET().build(),HttpResponse.BodyHandlers.ofByteArray());assertThat(r.statusCode()).isEqualTo(200);return r.body();}
    Map<String,Object> draftState(){return db.queryForMap("select v.draft_revision,p.total_duration_seconds,(select string_agg(id||title||narration||props::text,'|' order by order_no) from scenes where version_id=v.id) scenes,(select payload::text from stem_briefs where version_id=v.id) brief,(select count(*) from stem_receipts) receipts from script_versions v join clip_projects p on p.id=v.project_id where v.id=?",version);}
    /** Package 4: download, edit in Excel, preview (writes nothing), apply, send for review. */
    @Test void W01WorkbookPreviewWritesNothingAndApplyWritesBothSheets()throws Exception{
        db.update("update script_versions set status='DRAFT' where id=?",version);db.update("update clip_projects set script_status='DRAFT' where id=?",project);
        db.update("insert into stem_settings(workspace_id,revision,mode) values(?,1,'STRICT') on conflict(workspace_id) do update set mode='STRICT'",workspace);
        db.update("update clip_projects set curriculum_code=? where id=?",com.stemotion.domain.curriculum.CurriculumFixtures.HEAT_8,project);
        var early=call("POST",path("submit-review"),null,writer);assertThat(early.statusCode()).as(early.body()).isEqualTo(400);assertThat(early.body()).as("a STRICT workspace asks for the brief first").contains("TECH-BRIEF");
        for(String other:List.of(reviewer,producer))assertThat(call("GET",path("workbook"),null,other).statusCode()).isEqualTo(403);
        var same=json(multipart(path("workbook/preview"),null,"kich-ban.xlsx",workbook(),writer));assertThat(same.path("errors")).isEmpty();assertThat(same.path("sceneChanges")).isEmpty();assertThat(same.path("briefChanges")).isEmpty();assertThat(same.path("stemMissing").get(0).path("ruleId").asText()).isEqualTo("TECH-BRIEF");

        String scenes="Phân cảnh",brief="Hồ sơ STEM";var grid=com.stemotion.domain.script.workbook.Grid.of(workbook());
        grid.set(scenes,5,'D',"Vì sao đi trên băng lại dễ trượt hơn đi trên đường nhựa?").set(scenes,7,'B',"Trắc nghiệm STEM").set(scenes,7,'C',"Câu hỏi").set(scenes,7,'D',"Lực nào cản trở chuyển động?").set(scenes,7,'F',"Lực nào?").set(scenes,7,'G',"Ma sát\nTrọng lực").set(scenes,7,'H',"A").set(scenes,7,'I',"Ngược chiều").set(scenes,7,'E',9);
        int scope=grid.row(brief,"Phạm vi"),goal=grid.row(brief,"MT1"),task=grid.row(brief,"NV1");
        grid.set(brief,scope,'B',"Mô hình ma sát").set(brief,scope+1,'B',"Đeo găng").set(brief,scope+2,'B',"Thực hành nhóm").set(brief,goal,'B',"Đo lực").set(brief,goal,'C',"Đọc đúng số")
            .set(brief,task,'B',"Kéo gỗ").set(brief,task,'C',"Làm mẫu").set(brief,task,'D',"Lực kế").set(brief,task,'E',"Cẩn thận").set(brief,task,'F',"Bảng số liệu").set(brief,grid.row(brief,"1. Mở đầu"),'B',"1").set(brief,grid.row(brief,"6. Chia sẻ"),'B',"3");
        byte[] edited=grid.bytes();var before=draftState();
        var sent=multipart(path("workbook/preview"),null,"kich-ban.xlsx",edited,writer);assertThat(sent.statusCode()).as(new String(sent.body())).isEqualTo(200);var preview=json(sent);
        assertThat(preview.path("applied").asBoolean()).isFalse();assertThat(preview.path("errors")).isEmpty();assertThat(preview.path("sceneCount").asInt()).isEqualTo(3);assertThat(preview.path("sceneChanges")).hasSize(2);assertThat(preview.path("sceneChanges").get(1).path("before").isNull()).isTrue();
        assertThat(preview.path("briefChanges").toString()).contains("Mô hình ma sát").contains("Cảnh 3");assertThat(preview.path("stemMissing")).as(preview.path("stemMissing").toString()).isEmpty();
        assertThat(draftState()).as("a preview leaves the project as it was").isEqualTo(before);
        assertThat(db.queryForObject("select count(*) from stem_audit where target=?",Integer.class,version)).isZero();

        String apply=path("workbook")+"?scriptRevision="+preview.path("scriptRevision").asInt();
        assertThat(multipart(apply,null,"kich-ban.xlsx",edited,reviewer).statusCode()).isEqualTo(403);
        var applied=multipart(apply,null,"kich-ban.xlsx",edited,writer);assertThat(applied.statusCode()).as(new String(applied.body())).isEqualTo(200);assertThat(json(applied).path("applied").asBoolean()).isTrue();
        var stored=db.queryForList("select scene_type,title,duration_in_frames from scenes where version_id=? order by order_no",version);assertThat(stored).hasSize(3);assertThat(stored.get(2)).containsEntry("scene_type","STEM_QUIZ").containsEntry("duration_in_frames",270);
        String third=db.queryForObject("select id from scenes where version_id=? and order_no=3",String.class,version);assertThat(db.queryForObject("select payload::text from stem_briefs where version_id=?",String.class,version)).contains(third).contains("Kéo gỗ");
        assertThat(db.queryForObject("select total_duration_seconds from clip_projects where id=?",Integer.class,project)).isEqualTo(29);
        assertThat(multipart(apply,null,"kich-ban.xlsx",edited,writer).statusCode()).as("the draft moved on").isEqualTo(409);
        var again=json(multipart(path("workbook/preview"),null,"kich-ban.xlsx",workbook(),writer));assertThat(again.path("sceneChanges")).isEmpty();assertThat(again.path("briefChanges")).isEmpty();assertThat(again.path("warnings")).isEmpty();assertThat(again.path("briefRevision").isInt()).isTrue();
        var old=json(multipart(path("workbook/preview"),null,"kich-ban.xlsx",edited,writer));assertThat(old.path("warnings").toString()).contains("đã được sửa sau khi tải file mẫu");
        var submitted=call("POST",path("submit-review"),null,writer);assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
    }
    @Test void W02WorkbookWithMistakesWritesNothing()throws Exception{
        db.update("update script_versions set status='DRAFT' where id=?",version);db.update("update clip_projects set script_status='DRAFT' where id=?",project);
        String second=db.queryForObject("select id from scenes where version_id=? and order_no=2",String.class,version);assertThat(call("POST",path("qa-comments"),Map.of("sceneId",second,"content","Xem lại"),reviewer).statusCode()).isEqualTo(201);
        var before=draftState();var grid=com.stemotion.domain.script.workbook.Grid.of(workbook()).set("Phân cảnh",5,'D',"").clear("Phân cảnh",6);byte[] wrong=grid.bytes();
        var preview=json(multipart(path("workbook/preview"),null,"a.xlsx",wrong,writer));assertThat(preview.path("errors").toString()).contains("Phân cảnh, dòng 5: thiếu lời thoại").contains("có góp ý của người duyệt");
        var refused=multipart(path("workbook")+"?scriptRevision="+preview.path("scriptRevision").asInt(),null,"a.xlsx",wrong,writer);assertThat(refused.statusCode()).isEqualTo(400);assertThat(new String(refused.body(),java.nio.charset.StandardCharsets.UTF_8)).contains("WORKBOOK_INVALID").contains("dòng 5");
        String first=project;seed();var foreign=json(multipart(path("workbook/preview"),null,"a.xlsx",wrong,writer));assertThat(foreign.path("errors").toString()).contains("một dự án khác");project=first;version=db.queryForObject("select id from script_versions where project_id=?",String.class,first);
        assertThat(json(multipart(path("workbook/preview"),null,"a.xlsx",com.stemotion.domain.script.workbook.Grid.of(wrong).set("Phân cảnh",1,'J',"x").bytes(),writer)).path("errors").toString()).contains("không phải file mẫu");
        assertThat(multipart(path("workbook/preview"),null,"a.docx",wrong,writer).statusCode()).isEqualTo(400);assertThat(draftState()).isEqualTo(before);
        db.update("update script_versions set status='IN_REVIEW' where id=?",version);db.update("update clip_projects set script_status='IN_REVIEW' where id=?",project);
        var locked=multipart(path("workbook/preview"),null,"a.xlsx",com.stemotion.domain.script.workbook.Grid.of(workbook()).set("Phân cảnh",5,'C',"Tên khác").bytes(),writer);assertThat(locked.statusCode()).isEqualTo(400);
    }
    @Test void B01RenderedClipReviewDoesNotEnqueueReplacement()throws Exception{
        rendered(true);var approve=call("POST",path("approve-video"),Map.of("note","TEST_ONLY"),reviewer);assertThat(approve.statusCode()).as(approve.body()).isEqualTo(204);
        assertThat(db.queryForObject("select count(*) from render_jobs where project_id=?",Integer.class,project)).isEqualTo(1);
        assertThat(call("POST",path("publish"),publishBody(false),producer).statusCode()).isEqualTo(201);
    }
    @Test void B03WrongManifestHard409WritesNoArtifactEvenWithLegacyAck()throws Exception{
        String job=compositionApproved();ObjectNode bad=(ObjectNode)manifest(job);bad.put("renderInputHash","0".repeat(64));
        var r=callback(job,bad,"https://example.invalid/bad.mp4");assertThat(r.statusCode()).isEqualTo(409);assertThat(count("CLIP")).isZero();
        assertThat(db.queryForObject("select video_url from clip_projects where id=?",String.class,project)).isNull();
    }
    @Test void B03DuplicateSameCompletionNoopContradictoryCompletion409()throws Exception{
        String job=compositionApproved();JsonNode m=manifest(job);String url="https://example.invalid/"+project+".mp4";
        assertThat(callback(job,m,url).statusCode()).isEqualTo(200);assertThat(callback(job,m,url).statusCode()).isEqualTo(200);assertThat(count("CLIP")).isEqualTo(1);assertThat(callback(job,m,url+"?different=1").statusCode()).isEqualTo(409);
    }
    @Test void P02MissingManifestRequiresExplicitUnverifiedAndKeepsHistory()throws Exception{
        String job=compositionApproved();assertThat(callback(job,null,"https://example.invalid/"+project+".mp4").statusCode()).isEqualTo(200);
        var no=call("POST",path("publish"),publishBody(false),producer);assertThat(no.statusCode()).isEqualTo(409);assertThat(count("PUBLICATION")).isZero();assertThat(no.body()).contains("LEGACY_ACK_REQUIRED");
        assertThat(call("POST",path("publish"),publishBody(true),producer).statusCode()).isEqualTo(201);
        assertThat(db.queryForObject("select count(*) from status_histories where project_id=? and decision='APPROVED'",Integer.class,project)).isEqualTo(1);
        assertThat(db.queryForObject("select payload->>'verificationStatus' from stem_p5_snapshots where stage='PUBLICATION' and project_id=?",String.class,project)).isEqualTo("LEGACY_UNMAPPED");
    }
    @Test void P01ChangedCompositionBlocksPublishEvenExplicitUnverified()throws Exception{
        String job=compositionApproved();callback(job,manifest(job),"https://example.invalid/"+project+".mp4");
        db.update("update compositions set revision=revision+1 where project_id=?",project);
        assertThat(call("POST",path("publish"),publishBody(true),producer).statusCode()).isEqualTo(409);assertThat(count("PUBLICATION")).isZero();
    }
    @Test void P03YoutubeUnavailableAtomicNoWrite()throws Exception{
        String job=compositionApproved();callback(job,manifest(job),"https://example.invalid/"+project+".mp4");ObjectNode body=publishBody(false);body.set("targets",JSON.createArrayNode().add("YOUTUBE"));
        var r=call("POST",path("publish"),body,producer);assertThat(r.statusCode()).isEqualTo(503);assertThat(r.body()).contains("PUBLISH_TARGET_UNAVAILABLE");assertThat(count("PUBLICATION")).isZero();
    }
    @Test void G05ExistingMediaFailHardBlocksOffMode()throws Exception{
        // A failure that only the rendered media shows (captions past their scene) still blocks publishing.
        String job=compositionApproved();callback(job,manifest(job),"https://example.invalid/"+project+".mp4");
        db.update("update clips set qa_report=? where video_url=?","{\"captionSync\":{\"status\":\"ALIGNED\",\"scenes\":[{\"sceneId\":\"TEST_ONLY\",\"status\":\"ALIGNED\",\"narrationWords\":1,\"alignedWords\":1,\"sceneSec\":10.0,\"lastWordEnd\":12.0}]}}","https://example.invalid/"+project+".mp4");
        var qa=call("GET",path("qa-report"),null,producer);assertThat(qa.statusCode()).isEqualTo(200);assertThat(node(qa).path("passed").asBoolean()).isFalse();
        assertThat(call("POST",path("publish"),publishBody(true),producer).statusCode()).isEqualTo(400);assertThat(count("PUBLICATION")).isZero();
    }
    @Test void G05bFailingCompositionIsNeverApproved()throws Exception{
        db.update("update scenes set duration_in_frames=1 where version_id=?",version);
        var submit=submitVideo();assertThat(submit.statusCode()).as(submit.body()).isEqualTo(400);
        assertThat(submit.body()).contains("QA_FAILED").contains("\"findings\"");
        assertThat(db.queryForObject("select video_status from clip_projects where id=?",String.class,project)).isEqualTo("NOT_RENDERED");
        assertThat(count("SUBMISSION")).isZero();
        // A clip can still be in review with errors (sent before this rule, or by a finished render).
        db.update("update clip_projects set video_status='IN_QA' where id=?",project);
        var approve=call("POST",path("approve-video"),Map.of("note","TEST_ONLY"),reviewer);assertThat(approve.statusCode()).as(approve.body()).isEqualTo(400);
        assertThat(approve.body()).contains("QA_FAILED").contains("\"findings\"");
        assertThat(db.queryForObject("select video_status from clip_projects where id=?",String.class,project)).isEqualTo("IN_QA");
        assertThat(db.queryForObject("select count(*) from render_jobs where project_id=?",Integer.class,project)).isZero();
        assertThat(count("APPROVAL")).isZero();
        // The reviewer sends it back; the producer fixes it and the approval goes through.
        var back=call("POST",path("send-back"),Map.of("note","TEST_ONLY clip quá ngắn"),reviewer);assertThat(back.statusCode()).as(back.body()).isIn(200,204);
        assertThat(db.queryForObject("select video_status from clip_projects where id=?",String.class,project)).isEqualTo("NOT_RENDERED");
    }
    @Test void NarrationIsSyncedBeforeVideoReview()throws Exception{
        // Without synced narration the reviewer's web player has no captions: the producer is told which scenes.
        var refused=call("POST",path("submit-video-review"),Map.of(),producer);assertThat(refused.statusCode()).as(refused.body()).isEqualTo(400);
        assertThat(refused.body()).contains("NARRATION_NOT_SYNCED").contains("\"scenes\":[1,2]");
        assertThat(db.queryForObject("select video_status from clip_projects where id=?",String.class,project)).isEqualTo("NOT_RENDERED");
        assertThat(count("SUBMISSION")).isZero();
        // After the real sync path (a measured composition revision with captionWords) the clip goes to review.
        com.stemotion.support.NarrationSyncFixture.sync(context,project,producerId);
        var sent=call("POST",path("submit-video-review"),Map.of(),producer);assertThat(sent.statusCode()).as(sent.body()).isEqualTo(200);
        assertThat(db.queryForObject("select video_status from clip_projects where id=?",String.class,project)).isEqualTo("IN_QA");
    }
    @Test void B04SendBackDoesNotRequireStemPass()throws Exception{
        assertThat(submitVideo().statusCode()).isEqualTo(200);
        assertThat(call("POST",path("send-back"),Map.of("note","TEST_ONLY needs work"),reviewer).statusCode()).isEqualTo(204);
        assertThat(count("APPROVAL")).isZero();assertThat(count("SUBMISSION")).isEqualTo(1);
    }
    @Test void SnapshotImmutabilityAndRlsDoNotMutateExistingSchema()throws Exception{
        compositionApproved();assertThatThrownBy(()->db.update("update stem_p5_snapshots set assurance='BINDING_ONLY' where project_id=?",project)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(()->db.update("delete from stem_p5_snapshots where project_id=?",project)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(db.queryForObject("select count(*) from pg_class where relname in ('stem_p5_snapshots','stem_p5_compatibility') and relrowsecurity",Integer.class)).isEqualTo(2);
    }
    @Test void AdminWithoutReviewerSeatCannotAttachVideoAssessment()throws Exception{
        assertThat(submitVideo().statusCode()).isEqualTo(200);
        String brief=UUID.randomUUID().toString();db.update("insert into stem_briefs(id,version_id,payload) values(?,?,?::jsonb)",brief,version,JSON.writeValueAsString(com.stemotion.domain.stem.StemDtos.empty()));
        var assessment=Map.of("expectedBriefRevision",0,"expectedScriptRevision",0,"expectedModeRevision",0,"expectedCompositionRevision",1,"criteria",List.of(Map.of("key","TEST_ONLY","judgment","NOT_ASSESSED","rationale","TEST_ONLY not expert feedback","evidenceIds",List.of())),"idempotencyKey","p5-"+UUID.randomUUID());
        var r=call("POST",path("approve-video"),Map.of("note","TEST_ONLY","stemAssessment",assessment),admin);assertThat(r.statusCode()).isEqualTo(403);assertThat(count("APPROVAL")).isZero();assertThat(count("RENDER_INPUT")).isZero();
    }
    ObjectNode assessment()throws Exception{
        String brief=UUID.randomUUID().toString();db.update("insert into stem_briefs(id,version_id,payload) values(?,?,?::jsonb)",brief,version,JSON.writeValueAsString(com.stemotion.domain.stem.StemDtos.empty()));
        ObjectNode a=JSON.createObjectNode().put("expectedBriefRevision",0).put("expectedScriptRevision",0).put("expectedModeRevision",0).put("expectedCompositionRevision",1).put("idempotencyKey","p5-"+UUID.randomUUID());
        a.putArray("criteria").add(JSON.createObjectNode().put("key","TEST_ONLY").put("judgment","NOT_ASSESSED").put("rationale","TEST_ONLY not expert review").set("evidenceIds",JSON.createArrayNode()));return a;
    }
    @Test void ConcurrentKeyedApproveCreatesOneDecisionAssessmentSnapshotAndJob()throws Exception{
        submitVideo();JsonNode a=assessment();var body=Map.of("note","TEST_ONLY","stemAssessment",a);
        var first=java.util.concurrent.CompletableFuture.supplyAsync(()->{try{return call("POST",path("approve-video"),body,reviewer).statusCode();}catch(Exception e){throw new RuntimeException(e);}});
        var second=java.util.concurrent.CompletableFuture.supplyAsync(()->{try{return call("POST",path("approve-video"),body,reviewer).statusCode();}catch(Exception e){throw new RuntimeException(e);}});
        assertThat(first.get()).isEqualTo(204);assertThat(second.get()).isEqualTo(204);assertThat(count("APPROVAL")).isEqualTo(1);assertThat(count("RENDER_INPUT")).isEqualTo(1);
        assertThat(db.queryForObject("select count(*) from stem_assessments where version_id=?",Integer.class,version)).isEqualTo(1);
        assertThat(call("POST",path("approve-video"),Map.of("note","TEST_ONLY changed","stemAssessment",a),reviewer).statusCode()).isEqualTo(409);
    }
    /** The library names the criteria the reviewer approved by: the rubric's wording, or the key when the rubric has none. */
    @Test void L03LibraryNamesTheCriteriaTheVideoWasApprovedBy()throws Exception{
        submitVideo();var approve=call("POST",path("approve-video"),Map.of("note","TEST_ONLY","stemAssessment",assessment()),reviewer);assertThat(approve.statusCode()).as(approve.body()).isEqualTo(204);
        String job=db.queryForObject("select id from render_jobs where project_id=?",String.class,project);assertThat(callback(job,manifest(job),"https://example.invalid/"+project+".mp4").statusCode()).isEqualTo(200);
        var published=call("POST",path("publish"),publishBody(false),producer);assertThat(published.statusCode()).as(published.body()).isEqualTo(201);
        assertThat(node(call("GET","/library/clips/"+project,null,writer)).path("approval").path("criteria")).extracting(JsonNode::asText).containsExactly("TEST_ONLY");
        String rubric=UUID.randomUUID().toString();db.update("insert into stem_catalog(id,kind,logical_key,version_no,data) values(?,'RUBRIC',?,1,?::jsonb)",rubric,"TEST_ONLY-"+rubric,"{\"criteria\":[{\"key\":\"TEST_ONLY\",\"label\":\"Đúng yêu cầu cần đạt\"}]}");
        db.update("update stem_assessments set payload=jsonb_set(payload,'{rubricVersionId}',to_jsonb(?::text)) where version_id=?",rubric,version);
        assertThat(node(call("GET","/library/clips/"+project,null,writer)).path("approval").path("criteria")).extracting(JsonNode::asText).containsExactly("Đúng yêu cầu cần đạt");
    }
    @Test void G06ModeChangeBetweenLoadAndVideoApprovalRollsBackAllWrites()throws Exception{
        submitVideo();JsonNode a=assessment();
        var settings=Map.of("baseRevision",0,"mode","ADVISORY","policyVersionIds",List.of(),"idempotencyKey","p5-"+UUID.randomUUID());
        assertThat(call("PUT","/workspaces/"+workspace+"/stem-settings",settings,admin).statusCode()).isEqualTo(200);
        assertThat(call("POST",path("approve-video"),Map.of("note","TEST_ONLY","stemAssessment",a),reviewer).statusCode()).isEqualTo(409);assertThat(count("APPROVAL")).isZero();assertThat(count("RENDER_INPUT")).isZero();
    }
    @Test void FrozenInputTamperIsKnownMismatchAndCannotUseLegacyFallback()throws Exception{
        String job=compositionApproved();JsonNode m=manifest(job);db.update("update render_jobs set input_props=jsonb_set(input_props,'{title}','\"TEST_ONLY tampered\"') where id=?",job);
        assertThat(callback(job,m,"https://example.invalid/changed.mp4").statusCode()).isEqualTo(409);assertThat(count("CLIP")).isZero();
    }
    @Test void OldCallbackCannotReplaceCurrentUrlAfterCompositionChanged()throws Exception{
        String job=compositionApproved();JsonNode m=manifest(job);db.update("update compositions set revision=revision+1 where project_id=?",project);
        assertThat(callback(job,m,"https://example.invalid/old.mp4").statusCode()).isEqualTo(200);assertThat(count("CLIP")).isEqualTo(1);
        assertThat(db.queryForObject("select video_url from clip_projects where id=?",String.class,project)).isNull();
    }
    @Test void StatusReadIsAuthorizedAndNeverClaimsVerified()throws Exception{
        String job=compositionApproved();callback(job,manifest(job),"https://example.invalid/"+project+".mp4");
        var r=call("GET",path("stem-artifact-status"),null,writer);assertThat(r.statusCode()).as(r.body()).isEqualTo(200);assertThat(node(r).path("verificationStatus").asText()).isEqualTo("UNVERIFIED");assertThat(node(r).path("snapshotOrigin").path("snapshotId").asText()).isNotBlank();
        assertThat(call("GET",path("stem-artifact-status"),null,null).statusCode()).isIn(401,403);
    }
    @Test void P5RlsDeniesClientEvenWithExplicitSelectGrant()throws Exception{
        String role="p5_client_"+UUID.randomUUID().toString().replace("-","");db.execute("create role "+role+" noinherit");db.execute("grant usage on schema public to "+role);db.execute("grant select on stem_p5_snapshots,stem_p5_compatibility to "+role);
        compositionApproved();
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).execute(s->{db.execute("set local role "+role);assertThat(db.queryForObject("select count(*) from stem_p5_snapshots",Integer.class)).isZero();return null;});
    }
    @Test void AT21MeasuredTimingPreservesTechnicalAssessmentButSemanticEditNeedsNewReview()throws Exception{
        db.update("update script_versions set status='DRAFT' where id=?",version);db.update("update clip_projects set script_status='DRAFT' where id=?",project);
        ObjectNode a=assessment();a.remove("expectedCompositionRevision");
        assertThat(call("POST",path("submit-review"),Map.of(),writer).statusCode()).isEqualTo(200);
        var approved=call("POST",path("approve"),Map.of("note","TEST_ONLY not expert approval","stemAssessment",a),reviewer);assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        var tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        tx.execute(s->{
            var p=context.getBean(ClipProjectRepository.class).findById(project).orElseThrow();var v=context.getBean(ScriptVersionRepository.class).findById(version).orElseThrow();
            var compositions=context.getBean(com.stemotion.domain.production.service.CompositionService.class);var composition=compositions.ensure(p,v,producerId);
            Map<String,Integer> frames=new HashMap<>();db.queryForList("select id from scenes where version_id=?",String.class,version).forEach(id->frames.put(id,330));
            compositions.applyMeasured(project,version,composition.getRevision(),frames,Map.of(),producerId);return null;
        });
        assertThat(db.queryForObject("select count(*) from stem_p5_compatibility p join stem_p5_snapshots s on s.id=p.after_id where s.project_id=? and p.result='COMPATIBLE'",Integer.class,project)).isEqualTo(1);
        var status=node(call("GET",path("stem-artifact-status"),null,writer));assertThat(status.path("freshness").asText()).isEqualTo("CURRENT");assertThat(status.path("verificationStatus").asText()).isEqualTo("UNVERIFIED");
        var composition=node(call("GET",path("composition"),null,producer));ArrayNode scenes=(ArrayNode)composition.path("scenes");((ObjectNode)scenes.get(0)).put("title","TEST_ONLY changed semantic question");
        var save=call("PUT",path("composition"),Map.of("baseRevision",composition.path("revision").asInt(),"scenes",scenes),producer);assertThat(save.statusCode()).as(save.body()).isEqualTo(200);
        assertThat(node(call("GET",path("stem-artifact-status"),null,writer)).path("freshness").asText()).isEqualTo("NEEDS_REVIEW");
    }
    @Test void P5TransportBoundsRejectServerClaimsAndWhitespaceBeforeMutation()throws Exception{
        ObjectNode body=publishBody(true);body.put("verified",true);
        var claim=call("POST",path("publish"),body,producer);assertThat(claim.statusCode()).isEqualTo(400);assertThat(claim.body()).contains("STEM_INVALID_FIELD").contains("verified");
        var request=HttpRequest.newBuilder(URI.create(base+path("publish"))).header("Content-Type","application/json").header("Authorization","Bearer "+producer).POST(HttpRequest.BodyPublishers.ofString(" ".repeat(65537))).build();
        assertThat(HTTP.send(request,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(400);assertThat(count("PUBLICATION")).isZero();
    }
    @Test void NewMigrationRejectsWrongParentTypeWithoutChangingPublicSchema()throws Exception{
        String schema="p5_wrong_"+UUID.randomUUID().toString().replace("-","");db.execute("create schema "+schema);db.execute("create table "+schema+".users(id uuid primary key)");
        String sql=java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/db/stem-p5/V92000__stem_p5_artifact_snapshots_test_only.sql"));
        assertThatThrownBy(()->new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).execute(s->{db.execute("set local search_path="+schema+",pg_catalog");db.execute(sql);return null;})).isInstanceOf(org.springframework.dao.DataAccessException.class).hasMessageContaining("P5 prerequisite drift");
        assertThat(db.queryForObject("select to_regclass(?)::text",String.class,schema+".stem_p5_snapshots")).isNull();assertThat(db.queryForObject("select count(*) from flyway_schema_history where success",Integer.class)).isEqualTo(40);
    }
    @Test void B03RetryHasNewAttemptAndOldCompletionCannotWin()throws Exception{
        String old=compositionApproved();JsonNode oldManifest=manifest(old);
        ObjectNode failed=JSON.createObjectNode().put("jobId",old).put("status","FAILED").put("errorMessage","TEST_ONLY transient fake failure");
        var request=HttpRequest.newBuilder(URI.create(base+"/render/callback")).header("Content-Type","application/json").header("X-Render-Api-Key","e2e-worker-key").POST(HttpRequest.BodyPublishers.ofString(failed.toString())).build();
        var response=HTTP.send(request,HttpResponse.BodyHandlers.ofString());assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        String next=node(response).path("jobId").asText();assertThat(next).isNotEqualTo(old);assertThat(db.queryForObject("select attempt_count from render_jobs where id=?",Integer.class,next)).isEqualTo(2);
        assertThat(manifest(next).path("renderInputHash")).isEqualTo(oldManifest.path("renderInputHash"));assertThat(manifest(next).path("attemptToken")).isNotEqualTo(oldManifest.path("attemptToken"));
        assertThat(callback(old,oldManifest,"https://example.invalid/old-attempt.mp4").statusCode()).isEqualTo(200);assertThat(count("CLIP")).isZero();
        assertThat(callback(next,manifest(next),"https://example.invalid/"+project+".mp4").statusCode()).isEqualTo(200);assertThat(count("CLIP")).isEqualTo(1);
        assertThat(call("POST",path("publish"),publishBody(false),producer).statusCode()).isEqualTo(201);
    }
}
