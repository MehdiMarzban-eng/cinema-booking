create table films (
    id integer primary key,
    title text not null,
    genre text not null,
    minutes integer not null check (minutes > 0)
);

create table screenings (
    id bigint generated always as identity primary key,
    film_id integer not null references films,
    auditorium text not null,
    starts_at timestamptz not null,
    price_cents integer not null check (price_cents > 0),
    unique (auditorium, starts_at)
);

create table bookings (
    id uuid primary key,
    screening_id bigint not null references screenings,
    seats text not null,
    total_cents integer not null check (total_cents > 0),
    state text not null check (state in ('HELD','CONFIRMED','CANCELLED')),
    expires_at timestamptz not null,
    unique (screening_id, id)
);

-- One row per physical seat per performance. Only its current owner can occupy it.
create table inventory (
    screening_id bigint not null references screenings,
    seat text not null,
    booking_id uuid,
    primary key (screening_id, seat),
    foreign key (screening_id, booking_id) references bookings(screening_id, id)
);

create index inventory_booking on inventory (booking_id) where booking_id is not null;

insert into films values
    (1, 'After Orbit', 'Science fiction', 114),
    (2, 'Low Tide', 'Drama', 98),
    (3, 'Night Shift', 'Mystery', 106);
