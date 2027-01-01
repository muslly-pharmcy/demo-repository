import unittest
from verify_upgrade import APK, check_upgrade
A="a"*64; B="b"*64; P="com.musaly.secretary.voice"
class GuardTests(unittest.TestCase):
    def test_match(self): self.assertTrue(check_upgrade(APK(P,9,A), APK(P,10,A),P,A))
    def test_different_signer(self):
        with self.assertRaisesRegex(ValueError,"certificate differs"): check_upgrade(APK(P,9,A),APK(P,10,B),P,A)
    def test_unapproved_pin(self):
        with self.assertRaisesRegex(ValueError,"certificate differs"): check_upgrade(APK(P,9,A),APK(P,10,A),P,B)
    def test_different_id(self):
        with self.assertRaisesRegex(ValueError,"Application ID"): check_upgrade(APK(P,9,A),APK(P+".pilot",10,A),P,A)
    def test_no_version_increase(self):
        for version in (8,9):
            with self.assertRaisesRegex(ValueError,"versionCode"): check_upgrade(APK(P,9,A),APK(P,version,A),P,A)
    def test_empty_pin(self):
        with self.assertRaisesRegex(ValueError,"pin"): check_upgrade(APK(P,9,A),APK(P,10,A),P,"")
if __name__=="__main__": unittest.main()
