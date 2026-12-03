-- Sites found before the Egypt-only rule (US / regional sites of the brand): forget them so they are looked up again.
update public.restaurant_brands set site = null, offer_pages = '{}', pages_at = null, checked_at = null, logo = null
where site is not null and site !~* '(\.eg($|/)|egypt|/eg($|/))';
