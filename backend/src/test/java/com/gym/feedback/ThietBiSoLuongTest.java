package com.gym.feedback;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.http.Header;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

/**
 * Thiết bị có số lượng: Admin thêm/sửa/xóa được cả số lượng, số lượng phải ≥ 1, hội viên chỉ xem.
 * Máy mới (bảng trống) được nạp sẵn thiết bị mẫu để hội viên có gì mà chọn khi báo hỏng.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ThietBiSoLuongTest {

    @Container
    @SuppressWarnings("resource")
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("gymdb_test").withUsername("gym").withPassword("test");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("app.jwt.secret", () -> "chuoi-bi-mat-danh-rieng-cho-kiem-thu-du-32-ky-tu");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;

    private String tokenAdmin, tokenHoiVien;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.basePath = "/api/v1";

        jdbc.execute("SET session_replication_role = replica");
        jdbc.execute("TRUNCATE persons, users, members, employees, feedbacks, equipment RESTART IDENTITY CASCADE");
        jdbc.execute("SET session_replication_role = DEFAULT");

        tokenHoiVien = dangKy("Nguyen Van An", "0912345678");
        dangKy("Tran Quan Tri", "0900000001");
        jdbc.update("UPDATE users SET primary_role = 'ADMIN' WHERE username = '0900000001'");
        tokenAdmin = dangNhap("0900000001");
    }

    @Test
    @DisplayName("Admin thêm thiết bị kèm số lượng; bỏ trống số lượng thì mặc định 1")
    void themThietBiKemSoLuong() {
        given().contentType(ContentType.JSON).header(auth(tokenAdmin))
                .body(Map.of("name", "Máy chạy bộ", "roomName", "Khu cardio", "quantity", 8))
                .post("/equipment").then().statusCode(201).body("quantity", equalTo(8));
        given().contentType(ContentType.JSON).header(auth(tokenAdmin))
                .body(Map.of("name", "Tạ đơn 50kg"))
                .post("/equipment").then().statusCode(201).body("quantity", equalTo(1));
    }

    @Test
    @DisplayName("Số lượng phải từ 1 trở lên, cả lúc thêm lẫn lúc sửa")
    void soLuongPhaiTu1() {
        given().contentType(ContentType.JSON).header(auth(tokenAdmin))
                .body(Map.of("name", "Máy A", "quantity", 0))
                .post("/equipment").then().statusCode(400).body("code", equalTo("VALIDATION_FAILED"));

        int id = given().contentType(ContentType.JSON).header(auth(tokenAdmin))
                .body(Map.of("name", "Máy B", "quantity", 2))
                .post("/equipment").then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).header(auth(tokenAdmin))
                .body(Map.of("name", "Máy B", "quantity", -1, "status", "ACTIVE"))
                .put("/equipment/" + id).then().statusCode(400);
    }

    @Test
    @DisplayName("Admin sửa số lượng và xóa; hội viên xem được danh sách nhưng không sửa được")
    void suaXoaVaPhanQuyen() {
        int id = given().contentType(ContentType.JSON).header(auth(tokenAdmin))
                .body(Map.of("name", "Thảm yoga", "quantity", 10))
                .post("/equipment").then().statusCode(201).extract().path("id");

        given().contentType(ContentType.JSON).header(auth(tokenAdmin))
                .body(Map.of("name", "Thảm yoga", "quantity", 25, "status", "ACTIVE"))
                .put("/equipment/" + id).then().statusCode(200).body("quantity", equalTo(25));

        given().header(auth(tokenHoiVien)).get("/equipment").then().statusCode(200)
                .body("find { it.id == " + id + " }.quantity", equalTo(25));
        given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("name", "Thảm yoga", "quantity", 1, "status", "ACTIVE"))
                .put("/equipment/" + id).then().statusCode(403);

        given().header(auth(tokenAdmin)).delete("/equipment/" + id).then().statusCode(204);
        given().header(auth(tokenAdmin)).get("/equipment").then().body("id", not(hasItem(id)));
    }

    @Test
    @DisplayName("Bảng thiết bị rỗng thì khởi động nạp thiết bị mẫu có số lượng, và không nạp lại khi đã có dữ liệu")
    void seedThietBiMau() {
        jdbc.execute("TRUNCATE equipment RESTART IDENTITY CASCADE");
        org.springframework.boot.ApplicationRunner seed = seedRunner();
        try { seed.run(null); } catch (Exception e) { throw new RuntimeException(e); }

        Integer soDong = jdbc.queryForObject("SELECT count(*) FROM equipment", Integer.class);
        org.junit.jupiter.api.Assertions.assertEquals(15, soDong);
        Integer tong = jdbc.queryForObject("SELECT sum(quantity) FROM equipment", Integer.class);
        org.junit.jupiter.api.Assertions.assertTrue(tong > 15, "thiết bị mẫu phải có số lượng > 1 cái");

        try { seed.run(null); } catch (Exception e) { throw new RuntimeException(e); }
        org.junit.jupiter.api.Assertions.assertEquals(15,
                jdbc.queryForObject("SELECT count(*) FROM equipment", Integer.class));
    }

    @Autowired com.gym.common.config.DemoDataSeeder demoDataSeeder;

    private org.springframework.boot.ApplicationRunner seedRunner() {
        return demoDataSeeder.seedEquipment();
    }

    // ==================================================== tiện ích

    private String dangKy(String hoTen, String sdt) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("fullName", hoTen, "phone", sdt, "password", "MatKhau@2026"))
                .post("/auth/register").then().statusCode(201).extract().path("accessToken");
    }

    private String dangNhap(String sdt) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("username", sdt, "password", "MatKhau@2026"))
                .post("/auth/login").then().statusCode(200).extract().path("accessToken");
    }

    private Header auth(String token) {
        return new Header("Authorization", "Bearer " + token);
    }
}
