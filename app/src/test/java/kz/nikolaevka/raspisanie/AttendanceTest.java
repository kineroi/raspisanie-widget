package kz.nikolaevka.raspisanie;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** То же, что desktop/test/attendance.test.js. */
public class AttendanceTest {

    @Test
    public void namesAreFixed() {
        assertEquals("Иванов Иван Иванович", Attendance.fixName("ИВАНОВ ИВАН ИВАНОВИЧ"));
        assertEquals("Петров Петр Петрович", Attendance.fixName("Петров ПетрПетрович "));
        assertEquals("Сидорова Анна", Attendance.fixName("Сидоровa Анна"));
        assertEquals("Мамедов Али Гусейн оглы", Attendance.fixName("мамедов али гусейн оглы"));
        assertEquals("Римская-Корсакова Ольга", Attendance.fixName("Римская-корсакова Ольга"));
    }

    @Test
    public void schoolDays() throws Exception {
        JSONObject j = Attendance.empty();
        List<String> nov = Attendance.schoolDays(j, "2026-11");
        assertEquals("2026-11-02", nov.get(0));
        assertEquals(21, nov.size());
        List<String> dec = Attendance.schoolDays(j, "2026-12");
        assertFalse(dec.contains("2026-12-16"));
        assertEquals("2026-12-25", dec.get(dec.size() - 1));
        assertEquals("2027-01-11", Attendance.schoolDays(j, "2027-01").get(0));
        assertFalse(Attendance.schoolDays(j, "2027-03").contains("2027-03-23"));
        assertEquals(Arrays.asList("2026-09", "2026-10", "2026-11", "2026-12", "2027-01", "2027-02", "2027-03", "2027-04",
                "2027-05"), Attendance.months());
        assertEquals("2026-09", Attendance.defaultMonth("2026-08-20"));
        assertEquals("2026-10", Attendance.defaultMonth("2026-10-29"));
        // 1 четверть: с 1 сентября по 23 октября, осенние каникулы 26.10–01.11
        List<String> sep = Attendance.schoolDays(Attendance.empty(), "2026-09");
        assertEquals("2026-09-01", sep.get(0));
        assertEquals(22, sep.size());
        List<String> oct = Attendance.schoolDays(Attendance.empty(), "2026-10");
        assertEquals("2026-10-23", oct.get(oct.size() - 1));
        assertEquals(17, oct.size());
        assertFalse(Attendance.isSchoolDay(Attendance.empty(), "2026-10-26"));
        assertEquals("Ноябрь 2026", Attendance.monthTitle("2026-11"));

        Attendance.setSchoolDay(j, "2026-11-06", false);
        assertFalse(Attendance.isSchoolDay(j, "2026-11-06"));
        Attendance.setSchoolDay(j, "2026-11-06", true);
        assertTrue(Attendance.isSchoolDay(j, "2026-11-06"));
        // старый вид журнала
        JSONObject old = Attendance.normalize(new JSONObject("{\"offDays\":[\"2026-11-09\"],\"onDays\":[\"2026-11-07\"]}"));
        assertFalse(Attendance.isSchoolDay(old, "2026-11-09"));
        assertTrue(Attendance.isSchoolDay(old, "2026-11-07"));
        Attendance.setSchoolDay(j, "2026-12-16", true);
        assertTrue(Attendance.schoolDays(j, "2026-12").contains("2026-12-16"));
    }

    @Test
    public void marksAndStats() {
        JSONObject j = Attendance.empty();
        JSONObject c = Attendance.addClass(j, "4 класс");
        String sid = Attendance.addStudent(c, "Иванов Иван").optString("id");
        Attendance.setMark(j, "2026-11-02", sid, "sick", null);
        Attendance.setMark(j, "2026-11-03", sid, "absent", null);
        Attendance.setMark(j, "2026-11-04", sid, "other", "  соревнования ");
        assertEquals("соревнования", Attendance.getMark(j, "2026-11-04", sid).optString("note"));
        assertEquals("н", Attendance.markCode(Attendance.getMark(j, "2026-11-03", sid)));
        Attendance.Stats st = Attendance.monthStats(j, "2026-11", sid);
        assertEquals(3, st.total);
        assertEquals(1, st.invalid);
        Attendance.setMark(j, "2026-11-02", sid, "", null);
        assertNull(Attendance.getMark(j, "2026-11-02", sid));
        Attendance.removeStudent(j, c, sid);
        assertEquals(0, Attendance.sortedStudents(c).size());
    }

    @Test
    public void syncMerge() {
        long[] now = {1000};
        java.util.function.LongSupplier saved = Attendance.clock;
        Attendance.clock = () -> now[0];
        try {
            JSONObject base = Attendance.empty();
            JSONObject c = Attendance.addClass(base, "4 класс");
            String a = Attendance.addStudent(c, "Иванов Иван").optString("id");
            String b = Attendance.addStudent(c, "Петров Пётр").optString("id");
            JSONObject pc = Attendance.merge(base, Attendance.empty());
            JSONObject phone = Attendance.merge(base, Attendance.empty());

            now[0] = 2000;
            Attendance.setMark(pc, "2026-11-02", a, "sick", null);
            Attendance.setMark(phone, "2026-11-02", b, "absent", null);
            Attendance.setMark(phone, "2026-11-03", a, "free", null);
            now[0] = 3000;
            Attendance.setMark(pc, "2026-11-03", a, "", null);
            Attendance.removeStudent(phone, null, b);
            Attendance.setSchoolDay(pc, "2026-11-06", false);

            JSONObject m1 = Attendance.merge(pc, phone), m2 = Attendance.merge(phone, pc);
            assertTrue(Attendance.same(m1, m2));
            assertEquals("sick", Attendance.getMark(m1, "2026-11-02", a).optString("r"));
            assertNull(Attendance.getMark(m1, "2026-11-03", a));
            List<JSONObject> st = Attendance.sortedStudents(Attendance.sortedClasses(m1).get(0));
            assertEquals(1, st.size());
            assertEquals("Иванов Иван", st.get(0).optString("name"));
            assertFalse(Attendance.isSchoolDay(m1, "2026-11-06"));
            assertTrue(Attendance.same(Attendance.merge(m1, m1), m1));
        } finally {
            Attendance.clock = saved;
        }
    }

    @Test
    public void syncDedupesListsImportedTwice() {
        List<Attendance.Parsed> tpl = Arrays.asList(new Attendance.Parsed("4 класс", Arrays.asList("Иванов Иван", "Петров Пётр")));
        JSONObject pc = Attendance.empty();
        Attendance.importClasses(pc, tpl);
        JSONObject phone = Attendance.empty();
        Attendance.importClasses(phone, tpl);
        Attendance.importClasses(phone, Arrays.asList(new Attendance.Parsed("5 класс", Arrays.asList("Сидоров Сидор"))));
        String ivanPhone = Attendance.sortedStudents(Attendance.sortedClasses(phone).get(0)).get(0).optString("id");
        Attendance.setMark(phone, "2026-11-02", ivanPhone, "sick", null);

        JSONObject m = Attendance.merge(pc, phone);
        List<JSONObject> classes = Attendance.sortedClasses(m);
        assertEquals(2, classes.size());
        List<JSONObject> four = Attendance.sortedStudents(classes.get(0));
        assertEquals(2, four.size());
        assertEquals("sick", Attendance.getMark(m, "2026-11-02", four.get(0).optString("id")).optString("r"));
        JSONObject back = Attendance.merge(phone, m);
        assertTrue(Attendance.same(Attendance.merge(m, back), back));
        assertEquals(2, Attendance.sortedStudents(Attendance.sortedClasses(back).get(0)).size());
    }

    @Test
    public void readsDesktopJournal() throws Exception {
        // так журнал записывает программа на компьютере (JSON.stringify), школьный день по умолчанию — null
        String pc = "{\"classes\":[{\"id\":\"c1\",\"name\":\"4 класс\",\"t\":5,\"students\":[{\"id\":\"s1\","
                + "\"name\":\"Иванов Иван\",\"t\":5}]}],\"marks\":{\"2026-11-02\":{\"s1\":{\"r\":\"sick\",\"t\":6}}},"
                + "\"days\":{\"2026-11-06\":{\"school\":null,\"t\":7},\"2026-11-09\":{\"school\":false,\"t\":7}}}";
        JSONObject j = Attendance.merge(Attendance.empty(), new JSONObject(pc));
        assertEquals("sick", Attendance.getMark(j, "2026-11-02", "s1").optString("r"));
        assertTrue(Attendance.isSchoolDay(j, "2026-11-06"));
        assertFalse(Attendance.isSchoolDay(j, "2026-11-09"));
        assertTrue(Attendance.same(j, new JSONObject(pc)));
    }

    @Test
    public void alerts() {
        JSONObject j = Attendance.empty();
        JSONObject c = Attendance.addClass(j, "5 класс");
        String a = Attendance.addStudent(c, "Болеющий Ученик").optString("id");
        String b = Attendance.addStudent(c, "Прогульщик Ученик").optString("id");
        String d = Attendance.addStudent(c, "Хороший Ученик").optString("id");
        for (String day : new String[]{"2026-11-05", "2026-11-06", "2026-11-09", "2026-11-10"}) Attendance.setMark(j, day, a, "sick", null);
        Attendance.setMark(j, "2026-11-03", b, "absent", null);
        Attendance.setMark(j, "2026-11-09", b, "absent", null);
        Attendance.setMark(j, "2026-11-10", d, "sick", null);

        List<Attendance.Alert> list = Attendance.alerts(j, "2026-11-11");
        assertEquals(2, list.size());
        assertEquals("Болеющий Ученик (5 класс) болеет 4 учебных дня подряд — с 05.11", Attendance.alertText(list.get(0)));
        assertEquals("Прогульщик Ученик (5 класс): 2 пропуска без уважительной причины за 30 дней, последний 09.11",
                Attendance.alertText(list.get(1)));
        assertEquals(0, Attendance.alerts(j, "2026-12-15").size());
    }

    @Test
    public void templateImport() {
        String xml = "<w:body>" + p("Список учащихся 9 класса СЕНТЯБРЬ")
                + "<w:tbl>" + tr("№", "ФИО", "1") + tr("1", "ПЕТРОВ ПЁТР", "") + tr("2", "Сидоров Сидор&lt;", "") + "</w:tbl>"
                + p("Список учащихся 2 «Б» класса")
                + "<w:tbl>" + tr("№", "ФИО") + tr("1", "Иванова Анна") + "</w:tbl></w:body>";
        List<Attendance.Parsed> parsed = Attendance.parseTemplate(xml);
        assertEquals(2, parsed.size());
        assertEquals("9 класс", parsed.get(0).name);
        assertEquals(Arrays.asList("Петров Пётр", "Сидоров Сидор<"), parsed.get(0).students);
        assertEquals("2 Б класс", parsed.get(1).name);
        JSONObject j = Attendance.empty();
        assertEquals(Arrays.toString(new int[]{2, 3}), Arrays.toString(Attendance.importClasses(j, parsed)));
        assertEquals(Arrays.toString(new int[]{0, 0}), Arrays.toString(Attendance.importClasses(j, parsed)));
        assertEquals("2 Б класс", Attendance.sortedClasses(j).get(0).optString("name"));
    }

    @Test
    public void wordExport() throws Exception {
        JSONObject j = Attendance.empty();
        JSONObject c = Attendance.addClass(j, "4 класс");
        String sid = Attendance.addStudent(c, "Иванов Иван Иванович").optString("id");
        Attendance.setMark(j, "2026-11-02", sid, "absent", null);
        Attendance.setMark(j, "2026-11-03", sid, "other", "олимпиада <район>");
        String xml = Attendance.documentXml(j, "2026-11");
        assertTrue(xml.contains("Список учащихся 4 класса НОЯБРЬ 2026"));
        assertTrue(xml.contains("w:orient=\"landscape\""));
        assertTrue(xml.contains("w:fill=\"F2DCDB\""));
        assertTrue(xml.contains("w:fill=\"E4DFEC\""));
        java.util.Set<String> fills = new java.util.HashSet<>();
        for (Attendance.Reason r : Attendance.REASONS) {
            fills.add(r.fill);
            assertTrue(xml.contains("w:fill=\"" + r.fill + "\"/></w:rPr><w:t xml:space=\"preserve\"> " + r.code + " <"));
        }
        assertEquals(Attendance.REASONS.length, fills.size());
        assertTrue(xml.contains("Иванов И.И. (4 класс), 03.11: олимпиада &lt;район&gt;"));
        String header = xml.split("<w:tr>")[1];
        assertEquals(25, header.split("<w:tc>", -1).length - 1);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Attendance.writeDocx(j, "2026-11", out);
        int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                entries++;
                if (e.getName().equals("word/document.xml")) {
                    assertEquals(xml, new String(Attestation.readAll(zip, 1 << 22), StandardCharsets.UTF_8));
                }
            }
        }
        assertEquals(3, entries);
        assertEquals("Посещаемость — Ноябрь 2026.docx", Attendance.fileName("2026-11"));
    }

    /** Выдуманная школа с теми же трудностями, что в настоящей: одна фамилия в разных классах, брат и сестра. */
    @Test
    public void coldMarksWholeClasses() {
        JSONObject j = school();
        List<JSONObject> cls = Attendance.sortedClasses(j);
        JSONObject c3 = cls.get(0), c4 = cls.get(1), c5 = cls.get(2);
        String lis = null;
        for (JSONObject s : Attendance.sortedStudents(c4)) if (s.optString("name").startsWith("Лис")) lis = s.optString("id");
        String d = "2026-12-21";
        Attendance.setMark(j, d, lis, "sick", null);
        Attendance.Bulk r = Attendance.markClasses(j, d, Arrays.asList(c3.optString("id"), c4.optString("id")), "cold");
        assertEquals(4, r.marked);
        assertEquals(1, r.kept);
        for (JSONObject c : Arrays.asList(c3, c4)) {
            for (JSONObject s : Attendance.sortedStudents(c)) {
                String sid = s.optString("id");
                assertEquals(sid.equals(lis) ? "sick" : "cold", Attendance.getMark(j, d, sid).optString("r"));
            }
        }
        assertNull(Attendance.getMark(j, d, Attendance.sortedStudents(c5).get(0).optString("id")));
        assertEquals("нт", Attendance.markCode(Attendance.getMark(j, d, Attendance.sortedStudents(c3).get(0).optString("id"))));
        assertTrue(Attendance.reasonById("cold").valid);
        assertEquals(0, Attendance.markClasses(j, d, Arrays.asList(c3.optString("id")), "cold").marked);
        assertEquals(4, Attendance.unmarkClasses(j, d, Arrays.asList(c3.optString("id"), c4.optString("id")), "cold"));
        assertEquals("sick", Attendance.getMark(j, d, lis).optString("r"));
        assertNull(Attendance.getMark(j, d, Attendance.sortedStudents(c3).get(0).optString("id")));

        assertEquals(Arrays.asList("Лис Евгений · 6 класс · cold"), pick(Attendance.parseReply(j, "6 класс: Лис — низкая температура")));
        assertEquals(Arrays.asList("Лис Евгений · 6 класс · sick"), pick(Attendance.parseReply(j, "6 класс: Лис — температура, болеет")));
        assertEquals("missing_due", Absence.code("cold"));
    }

    private static JSONObject school() {
        JSONObject j = Attendance.empty();
        add(j, "3 класс", "Котов Николай Петрович", "Котова Алиса Денисовна");
        add(j, "4 класс", "Котов Александр Петрович", "Лис Кирилл Сергеевич", "Иванова Анна Петровна");
        add(j, "5 класс", "Котов Сергей Денисович");
        add(j, "6 класс", "Лис Евгений Сергеевич");
        return j;
    }

    private static void add(JSONObject j, String cls, String... names) {
        JSONObject c = Attendance.addClass(j, cls);
        for (String n : names) Attendance.addStudent(c, n);
    }

    /** «Фамилия Имя · класс · причина» по каждому найденному. */
    private static List<String> pick(Attendance.Reply r) {
        List<String> out = new java.util.ArrayList<>();
        for (Attendance.ReplyItem it : r.items) {
            String[] p = it.name.split(" ");
            out.add(p[0] + " " + p[1] + " · " + it.cls + " · " + it.reason);
        }
        return out;
    }

    @Test
    public void replyClassAndReason() {
        Attendance.Reply r = Attendance.parseReply(school(), "4 кл: Котов, Иванова болеют");
        assertEquals(Arrays.asList("Котов Александр · 4 класс · sick", "Иванова Анна · 4 класс · sick"), pick(r));
        assertEquals(0, r.unknown.size());
    }

    @Test
    public void replySameSurnamesAndCases() {
        JSONObject j = school();
        assertEquals(Arrays.asList("Котов Николай · 3 класс · sick"), pick(Attendance.parseReply(j, "Котов Николай болеет")));
        Attendance.Reply other = Attendance.parseReply(j, "Котова Алиса — соревнования");
        assertEquals(Arrays.asList("Котова Алиса · 3 класс · other"), pick(other));
        assertEquals("Котова Алиса — соревнования", other.items.get(0).note);
        assertEquals(Arrays.asList("Котов Сергей · 5 класс · sick"), pick(Attendance.parseReply(j, "у Котова Сергея температура")));
        Attendance.Reply amb = Attendance.parseReply(j, "Котов отсутствует");
        assertEquals(1, amb.items.size());
        assertEquals("", amb.items.get(0).sid);
        assertEquals("", amb.items.get(0).reason);
        assertEquals(3, amb.items.get(0).options.size());
    }

    @Test
    public void replyMessagesPresentUnknown() {
        String text = "[01.11.26, 09:05] Мария Ивановна: 6 класс\nЛис\nпо семейным\n"
                + "[01.11.26, 09:07] Ольга Петровна: 3 класс все на месте\n"
                + "[01.11.26, 09:10] Нина Сергеевна: 5 кл: Сергей без уважительной причины\n"
                + "Сидоров болеет";
        Attendance.Reply r = Attendance.parseReply(school(), text);
        assertEquals(Arrays.asList("Лис Евгений · 6 класс · family", "Котов Сергей · 5 класс · absent"), pick(r));
        assertEquals(Arrays.asList("3 класс"), r.present);
        assertEquals(Arrays.asList("Сидоров"), r.unknown);
    }

    @Test
    public void replyClassLetterAndReasonFirst() {
        assertEquals(Arrays.asList("Иванова Анна · 4 класс · free", "Лис Кирилл · 4 класс · free"),
                pick(Attendance.parseReply(school(), "4а Иванова, Лис - освобождение")));
        assertEquals(Arrays.asList("Лис Кирилл · 4 класс · sick", "Иванова Анна · 4 класс · sick"),
                pick(Attendance.parseReply(school(), "4 класс\nБолеют:\nЛис Кирилл\nИванова")));
    }

    @Test
    public void birthdaysParseOrderAge() {
        Attendance.BirthdayList r = Attendance.parseBirthdays(
                "СИДОРОВ\tПЁТР\tИВАНОВИЧ\t29.04.2013\r\n\nКотова Анна 5.1.2014\nБез даты Ученик\nЛис Кирилл 31.02.2013");
        assertEquals(2, r.items.size());
        assertEquals("Сидоров Пётр Иванович", r.items.get(0)[0]);
        assertEquals("2013-04-29", r.items.get(0)[1]);
        assertEquals("2014-01-05", r.items.get(1)[1]);
        assertEquals(Arrays.asList("Без даты Ученик", "Лис Кирилл 31.02.2013"), r.bad);

        JSONObject j = Attendance.empty();
        Attendance.addBirthdays(j, Arrays.asList(new String[]{"Сидоров Пётр", "2013-11-06"},
                new String[]{"Котова Анна", "2014-01-05"}, new String[]{"Лис Кирилл", "2012-02-29"}));
        List<Attendance.Birthday> up = Attendance.upcomingBirthdays(j, java.time.LocalDate.of(2026, 11, 6));
        assertEquals("Сидоров Пётр", up.get(0).name);
        assertEquals(0, up.get(0).daysLeft);
        assertEquals(13, up.get(0).age);
        assertEquals("Сидоров Пётр, 13 лет", Attendance.birthdayText(up.get(0)));
        assertEquals(java.time.LocalDate.of(2027, 2, 28), up.get(2).next);
        assertEquals(java.time.LocalDate.of(2028, 2, 29),
                Attendance.nextBirthday(java.time.LocalDate.of(2012, 2, 29), java.time.LocalDate.of(2028, 1, 1)));
    }

    @Test
    public void birthdaysSyncWithoutDuplicates() {
        java.util.List<String[]> list = java.util.Collections.singletonList(new String[]{"Сидоров Пётр", "2013-04-29"});
        JSONObject pc = Attendance.empty(), phone = Attendance.empty();
        assertEquals(1, Attendance.addBirthdays(pc, list)[0]);
        assertEquals(1, Attendance.addBirthdays(pc, list)[1]);
        Attendance.addBirthdays(phone, list);
        JSONObject m = Attendance.merge(pc, phone);
        assertEquals(1, Attendance.upcomingBirthdays(m, java.time.LocalDate.of(2026, 11, 6)).size());
        // журнал, записанный старой версией без дней рождения, ничего не ломает
        assertEquals(1, Attendance.upcomingBirthdays(Attendance.merge(m, Attendance.empty()), java.time.LocalDate.of(2026, 11, 6)).size());
    }

    private static String p(String t) {
        return "<w:p><w:r><w:t xml:space=\"preserve\">" + t + "</w:t></w:r></w:p>";
    }

    private static String tr(String... cells) {
        StringBuilder sb = new StringBuilder("<w:tr w:rsidR=\"1\">");
        for (String c : cells) sb.append("<w:tc><w:tcPr/>").append(p(c)).append("</w:tc>");
        return sb.append("</w:tr>").toString();
    }
}
