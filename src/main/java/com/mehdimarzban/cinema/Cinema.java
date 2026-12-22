package com.mehdimarzban.cinema;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@SpringBootApplication
@EnableScheduling
public class Cinema {
    public static void main(String[] args) {
        SpringApplication.run(Cinema.class, args);
    }

    @Bean
    ApplicationRunner seed(Programme programme) {
        return args -> programme.refresh();
    }
}

@Component
class Programme {
    private final JdbcTemplate db;

    Programme(JdbcTemplate db) {
        this.db = db;
    }

    @Scheduled(cron = "0 0 0 * * *", zone = "America/Edmonton")
    @Transactional
    public void refresh() {
        // Each film has its own screen. Insert seats only for newly created shows.
        db.update("""
            with added as (
                insert into screenings (film_id, auditorium, starts_at, price_cents)
                select f.id, 'Screen ' || f.id,
                    ((now() at time zone 'America/Edmonton')::date + d + t) at time zone 'America/Edmonton',
                    case when t < time '17:00' then 1100 else 1500 end
                from films f cross join generate_series(0, 6) d
                cross join (values (time '15:00'), (time '18:00'), (time '21:00')) times(t)
                on conflict do nothing returning id
            )
            insert into inventory (screening_id, seat)
            select id, chr(65 + r) || n from added
            cross join generate_series(0, 5) r cross join generate_series(1, 10) n
            """);
    }
}
