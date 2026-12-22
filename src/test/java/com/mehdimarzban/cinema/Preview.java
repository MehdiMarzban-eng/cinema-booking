package com.mehdimarzban.cinema;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.boot.SpringApplication;

/** Run the demo with a disposable local database, without Docker. */
public class Preview {
    public static void main(String[] args) throws Exception {
        var db = EmbeddedPostgres.start();
        SpringApplication.run(Cinema.class,
            "--spring.datasource.url=" + db.getJdbcUrl("postgres", "postgres"),
            "--spring.datasource.username=postgres", "--spring.datasource.password=",
            "--server.address=127.0.0.1", "--server.port=8080");
    }
}
