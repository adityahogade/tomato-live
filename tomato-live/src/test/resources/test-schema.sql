CREATE TABLE public.users (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    email character varying NOT NULL,
    password_hash character varying NOT NULL,
    role character varying NOT NULL,
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT users_pkey PRIMARY KEY (id),
    CONSTRAINT users_email_key UNIQUE (email),
    CONSTRAINT users_role_check CHECK (role IN ('CUSTOMER', 'RESTAURANT', 'RIDER', 'ADMIN'))
);

CREATE TABLE public.restaurants (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL,
    name character varying NOT NULL,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    is_active boolean NOT NULL DEFAULT true,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT restaurants_pkey PRIMARY KEY (id),
    CONSTRAINT restaurants_user_id_key UNIQUE (user_id),
    CONSTRAINT restaurants_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id),
    CONSTRAINT restaurants_latitude_check CHECK (latitude >= -90 AND latitude <= 90),
    CONSTRAINT restaurants_longitude_check CHECK (longitude >= -180 AND longitude <= 180)
);

CREATE TABLE public.riders (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL,
    capacity integer NOT NULL DEFAULT 2,
    is_available boolean NOT NULL DEFAULT true,
    last_seen_at timestamp with time zone,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT riders_pkey PRIMARY KEY (id),
    CONSTRAINT riders_user_id_key UNIQUE (user_id),
    CONSTRAINT riders_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id),
    CONSTRAINT riders_capacity_check CHECK (capacity > 0)
);

CREATE TABLE public.orders (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    customer_id uuid NOT NULL,
    restaurant_id uuid NOT NULL,
    status character varying NOT NULL DEFAULT 'PLACED',
    delivery_latitude double precision NOT NULL,
    delivery_longitude double precision NOT NULL,
    total_amount numeric NOT NULL,
    assigned_rider_id uuid,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT orders_pkey PRIMARY KEY (id),
    CONSTRAINT orders_customer_id_fkey FOREIGN KEY (customer_id) REFERENCES public.users(id),
    CONSTRAINT orders_restaurant_id_fkey FOREIGN KEY (restaurant_id) REFERENCES public.restaurants(id),
    CONSTRAINT orders_assigned_rider_id_fkey FOREIGN KEY (assigned_rider_id) REFERENCES public.riders(id),
    CONSTRAINT orders_status_check CHECK (status IN ('PLACED', 'ACCEPTED', 'READY', 'PICKED_UP', 'DELIVERED', 'CANCELLED')),
    CONSTRAINT orders_delivery_latitude_check CHECK (delivery_latitude >= -90 AND delivery_latitude <= 90),
    CONSTRAINT orders_delivery_longitude_check CHECK (delivery_longitude >= -180 AND delivery_longitude <= 180),
    CONSTRAINT orders_total_amount_check CHECK (total_amount >= 0)
);

CREATE TABLE public.order_items (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    order_id uuid NOT NULL,
    item_name character varying NOT NULL,
    quantity integer NOT NULL,
    unit_price numeric NOT NULL,
    CONSTRAINT order_items_pkey PRIMARY KEY (id),
    CONSTRAINT order_items_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id) ON DELETE CASCADE,
    CONSTRAINT order_items_quantity_check CHECK (quantity > 0),
    CONSTRAINT order_items_unit_price_check CHECK (unit_price >= 0)
);

CREATE TABLE public.payments (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    order_id uuid NOT NULL,
    provider_payment_id character varying,
    amount numeric NOT NULL,
    status character varying NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT payments_pkey PRIMARY KEY (id),
    CONSTRAINT payments_order_id_key UNIQUE (order_id),
    CONSTRAINT payments_provider_payment_id_key UNIQUE (provider_payment_id),
    CONSTRAINT payments_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id),
    CONSTRAINT payments_amount_check CHECK (amount >= 0),
    CONSTRAINT payments_status_check CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'REFUNDED'))
);

CREATE TABLE public.dispatch_offers (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    order_id uuid NOT NULL,
    rider_id uuid NOT NULL,
    status character varying NOT NULL DEFAULT 'PENDING',
    expires_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    responded_at timestamp with time zone,
    CONSTRAINT dispatch_offers_pkey PRIMARY KEY (id),
    CONSTRAINT dispatch_offers_order_id_rider_id_created_at_key UNIQUE (order_id, rider_id, created_at),
    CONSTRAINT dispatch_offers_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id) ON DELETE CASCADE,
    CONSTRAINT dispatch_offers_rider_id_fkey FOREIGN KEY (rider_id) REFERENCES public.riders(id),
    CONSTRAINT dispatch_offers_status_check CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'EXPIRED'))
);

CREATE TABLE public.assignments (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    order_id uuid NOT NULL,
    rider_id uuid NOT NULL,
    assigned_at timestamp with time zone NOT NULL DEFAULT now(),
    released_at timestamp with time zone,
    CONSTRAINT assignments_pkey PRIMARY KEY (id),
    CONSTRAINT assignments_order_id_key UNIQUE (order_id),
    CONSTRAINT assignments_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id),
    CONSTRAINT assignments_rider_id_fkey FOREIGN KEY (rider_id) REFERENCES public.riders(id)
);

CREATE TABLE public.order_events (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    order_id uuid NOT NULL,
    event_type character varying NOT NULL,
    from_status character varying,
    to_status character varying,
    event_data jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT order_events_pkey PRIMARY KEY (id),
    CONSTRAINT order_events_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id) ON DELETE CASCADE
);

CREATE TABLE public.idempotency_records (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    idempotency_key character varying NOT NULL,
    user_id uuid NOT NULL,
    request_hash character varying NOT NULL,
    response_status integer,
    response_body jsonb,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT idempotency_records_pkey PRIMARY KEY (id),
    CONSTRAINT idempotency_records_idempotency_key_key UNIQUE (idempotency_key),
    CONSTRAINT idempotency_records_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id)
);

CREATE TABLE public.webhook_events (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    provider_event_id character varying NOT NULL,
    event_type character varying NOT NULL,
    order_id uuid,
    payload jsonb NOT NULL,
    processed_at timestamp with time zone,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT webhook_events_pkey PRIMARY KEY (id),
    CONSTRAINT webhook_events_provider_event_id_key UNIQUE (provider_event_id),
    CONSTRAINT webhook_events_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id)
);

CREATE TABLE public.outbox_events (
    id uuid NOT NULL DEFAULT gen_random_uuid(),
    aggregate_type character varying NOT NULL,
    aggregate_id uuid NOT NULL,
    event_type character varying NOT NULL,
    payload jsonb NOT NULL,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    published_at timestamp with time zone,
    attempts integer NOT NULL DEFAULT 0,
    CONSTRAINT outbox_events_pkey PRIMARY KEY (id),
    CONSTRAINT outbox_events_attempts_check CHECK (attempts >= 0)
);
