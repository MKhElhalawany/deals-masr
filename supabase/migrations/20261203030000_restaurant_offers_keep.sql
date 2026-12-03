-- An offer is switched off only after it has been missing for 2 days (one AI read can miss a banner): bring back the
-- offers that were switched off by a single missed read.
update public.restaurant_offers set active = true where not active and seen_at > now() - interval '2 days';
