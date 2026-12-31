package de.jeffrey_groneberg.kidsgptlive.service.impl;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.dao.ProfileDao;
import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.InvalidInputException;
import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.model.ScreenColor;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.NotFoundException;
import de.jeffrey_groneberg.kidsgptlive.service.ProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class ProfileServiceImpl implements ProfileService {
    private final ProfileDao profiles;

    ProfileServiceImpl(ProfileDao profiles) {
        this.profiles = profiles;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Profile> all() {
        return profiles.findAllByOrderByPositionAscNameAsc();
    }

    @Override
    @Transactional(readOnly = true)
    public Profile get(String id) {
        return profiles.findById(id).orElseThrow(() -> new NotFoundException(Text.PROFILE_IS_GONE));
    }

    @Override
    public Profile add(String name, ScreenColor color, AgeGroup ageGroup) {
        int position = all().stream().mapToInt(Profile::getPosition).max().orElse(0) + 1;
        return profiles.save(new Profile(name, color, ageGroup, position));
    }

    @Override
    public Profile change(String id, String name, ScreenColor color, AgeGroup ageGroup) {
        Profile profile = get(id);
        profile.change(name, color, ageGroup);
        return profile;
    }

    @Override
    public void remove(String id) {
        if (Profile.EVERYBODY.equals(id)) {
            throw new InvalidInputException(Text.PROFILE_STAYS);
        }
        // The database deletes the talks of this person as well.
        profiles.delete(get(id));
    }
}
